package com.axportal.document;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.UserPrincipal;
import com.axportal.document.domain.Document;
import com.axportal.document.dto.DocumentResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * DOC01 목록과 DOC02 상세. 활성 세션이면 부를 수 있고 사업 범위를 서버가 검사한다.
 *
 * 관리자 전용인 등록·수정은 /api/admin/documents에 따로 둔다.
 */
@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentQueryService documentQueryService;
    private final DocumentStorage documentStorage;

    /** DOC01. businessId는 필수다. */
    @GetMapping
    public PageResponse<DocumentResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String typeId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return documentQueryService.list(principal.userId(), businessId, q, typeId, page, size);
    }

    /** DOC02. 파일 경로는 응답에 싣지 않는다. */
    @GetMapping("/{documentId}")
    public DocumentResponse get(@AuthenticationPrincipal UserPrincipal principal,
                                @PathVariable String documentId) {
        return documentQueryService.get(principal.userId(), documentId);
    }

    /**
     * DOC03. PDF를 내려준다.
     *
     * Range를 받으면 그 구간만 206으로 준다. 뷰어가 큰 PDF의 뒷쪽을 먼저 열 때 쓴다.
     * 읽을 수 없는 구간은 416이고, 본문 없이 Content-Range만 돌려준다. 명세 1.1이
     * 파일 응답을 JSON 봉투의 예외로 두고 있어 여기에는 오류 본문을 싣지 않는다.
     *
     * 파일을 inline으로 내린다. 브라우저 안에서 열어야 하고, 저장 경로는 노출하지 않는다.
     */
    @GetMapping("/{documentId}/file")
    public ResponseEntity<?> file(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable String documentId,
                                  @RequestParam(required = false) Integer fileVersion,
                                  @RequestHeader HttpHeaders requestHeaders) throws IOException {
        Document document = documentQueryService.requireFile(principal.userId(), documentId);
        if (fileVersion != null && fileVersion != document.getFileVersion()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        Resource resource = new FileSystemResource(
                documentStorage.resolve(document.getStoragePath()));
        if (!resource.exists()) {
            // DB는 파일이 있다고 하는데 장비에 없다. 복구 중이거나 손으로 지운 경우다
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        long length = resource.contentLength();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(document.getFileName(), StandardCharsets.UTF_8)
                .build());

        List<HttpRange> ranges;
        try {
            ranges = requestHeaders.getRange();
        } catch (IllegalArgumentException e) {
            // bytes= 로 시작하지 않거나 구간이 너무 많으면 파싱에서 터진다.
            // 해석할 수 없는 Range는 무시하고 전체를 주는 것이 규칙이다(RFC 9110 14.2).
            //
            // 여기서만 Resource가 아니라 바이트로 내보낸다. 본문이 Resource이고 Range
            // 헤더가 붙어 있으면 스프링이 그 헤더를 다시 읽어 구간 응답으로 바꾸려 하고,
            // 파싱이 또 실패하니 416으로 내려 버린다. 바이트로 두면 그 처리를 타지 않는다.
            // 파일 하나가 20MB를 넘지 않고 형식이 틀린 Range는 드물어 통째로 읽어도 된다
            byte[] whole = slice(resource, 0, length);
            headers.setContentLength(whole.length);
            return new ResponseEntity<>(whole, headers, HttpStatus.OK);
        }
        if (ranges.isEmpty()) {
            headers.setContentLength(length);
            return new ResponseEntity<>(resource, headers, HttpStatus.OK);
        }

        // 여러 구간을 한 번에 요구해도 첫 구간만 준다. 뷰어가 쓰는 건 그것뿐이다
        HttpRange range = ranges.get(0);
        long start;
        long end;
        try {
            start = range.getRangeStart(length);
            end = range.getRangeEnd(length);
        } catch (IllegalArgumentException e) {
            return rangeNotSatisfiable(headers, length);
        }
        // HttpRange는 파일 길이를 넘는 시작 위치를 걸러 주지 않는다. 그대로 두면
        // 읽을 길이가 음수가 되어 읽다가 터진다. 빈 파일도 여기서 걸린다
        if (start >= length || start > end) {
            return rangeNotSatisfiable(headers, length);
        }

        byte[] slice = slice(resource, start, end - start + 1);
        headers.set(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + length);
        headers.setContentLength(slice.length);
        return new ResponseEntity<>(slice, headers, HttpStatus.PARTIAL_CONTENT);
    }

    /** 본문 없이 전체 길이만 알려 준다. 뷰어가 범위를 다시 잡는다. */
    private ResponseEntity<?> rangeNotSatisfiable(HttpHeaders headers, long length) {
        headers.set(HttpHeaders.CONTENT_RANGE, "bytes */" + length);
        return new ResponseEntity<>(headers, HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
    }

    /**
     * 요청한 구간만 읽어 바이트로 돌려준다.
     *
     * ResourceRegion으로 돌려주면 그 타입을 쓸 메시지 컨버터에 기대게 되는데, 없으면
     * 500이 나간다. 직접 읽으면 바이트 컨버터만 쓰므로 동작이 예측된다.
     *
     * 파일 하나가 20MB를 넘지 않아 구간을 메모리에 올려도 된다(명세 DOC04). 전체를
     * 받는 요청은 위의 Range 없는 길로 가고, 그쪽은 파일을 흘려보낸다.
     */
    private byte[] slice(Resource resource, long start, long count) throws IOException {
        try (InputStream in = resource.getInputStream()) {
            in.skipNBytes(start);
            return in.readNBytes((int) Math.min(count, Integer.MAX_VALUE));
        }
    }
}
