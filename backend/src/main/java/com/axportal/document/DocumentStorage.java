package com.axportal.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 문서 파일을 장비의 폴더에 둔다. 경로 규칙이 이 클래스에만 있다.
 *
 * 저장 경로는 기준 폴더 아래 businessId/uuid.pdf다. 원본 파일명을 경로에 쓰지 않는다.
 * 파일 이름에 개인정보가 들어갈 수 있고(명세 DOC08), 한글·공백·상위 경로 기호가 섞이면
 * 경로를 벗어나는 요청을 만들 수 있다. 원본 이름은 documents.file_name에만 두고
 * 내려받을 때 Content-Disposition으로 돌려준다.
 *
 * uuid를 쓰는 이유는 문서 id가 INSERT 뒤에야 나오는데 FILE 문서에는 storage_path가
 * 있어야 하기 때문이다(V1 ck_documents_source_pair). id로 경로를 만들면 저장을 두 번
 * 해야 한다. 파일을 바꿀 때마다 새 uuid를 쓰므로 "새 파일을 이전 파일과 다른 경로에
 * 저장한다"는 DOC06의 요구도 함께 지켜진다.
 *
 * DB에는 기준 폴더를 뺀 상대 경로만 넣는다. 컨테이너 안 경로와 장비 경로가 다른데
 * 절대 경로를 저장하면 배포 환경이 바뀔 때 행을 전부 고쳐야 한다.
 *
 * 기준 폴더는 운영에서 장비의 ./data/uploads를 볼륨으로 꽂고 UPLOAD_DIR로 경로를
 * 넘긴다. 백업 스크립트도 이 폴더를 챙긴다. NLP 컨테이너를 붙일 때 같은 폴더를
 * 읽기 전용으로 꽂고 여기 저장한 상대 경로를 그대로 읽을 예정이다. 기본값은 개발용이다.
 */
@Slf4j
@Component
public class DocumentStorage {

    private final Path root;

    public DocumentStorage(@Value("${app.document.storage-dir:./data/documents}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    /** 저장한 파일의 상대 경로와 해시, 크기. */
    public record Stored(String path, String hash, long size) {
    }

    public Stored save(Long businessId, byte[] content) {
        String relative = businessId + "/" + UUID.randomUUID() + ".pdf";
        Path target = root.resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException("문서 파일을 저장하지 못했다 path=" + relative, e);
        }
        return new Stored(relative, sha256(content), content.length);
    }

    /**
     * 상대 경로를 실제 경로로 바꾼다.
     *
     * 기준 폴더를 벗어나면 거부한다. storage_path는 서버가 만든 값이라 지금은 벗어날 수
     * 없지만, 가져오기나 손으로 고친 행이 들어오면 상위 경로 기호로 장비의 다른 파일을
     * 읽을 수 있다. 읽기 직전에 한 번 더 본다.
     */
    public Path resolve(String storagePath) {
        Path target = root.resolve(storagePath).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("기준 폴더를 벗어난 경로다 path=" + storagePath);
        }
        return target;
    }

    /**
     * 파일을 지운다. 없으면 조용히 넘어간다.
     *
     * DB 저장이 실패해 되돌릴 때와 DOC07·DOC08에서 쓴다. 지우기 자체가 실패해도
     * 부르는 쪽의 작업을 막지 않는다. 남은 파일은 화면에 보이지 않고, 여기서 예외를
     * 올리면 DB를 되돌리지 못해 더 나쁜 상태가 된다.
     */
    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(resolve(storagePath));
        } catch (IOException | IllegalArgumentException e) {
            log.warn("문서 파일을 지우지 못했다 path={}", storagePath, e);
        }
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}