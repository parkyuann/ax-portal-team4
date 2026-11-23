package com.axportal.document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 파일을 실제로 쓰고 지우는지 본다.
 *
 * 스프링을 띄우지 않는다. 임시 폴더를 기준 폴더로 주고 디스크만 확인한다.
 * DOC07·DOC08의 삭제는 커밋 뒤에 일어나 트랜잭션 테스트에서는 그 시점이 오지
 * 않으므로, "정말 지워지는가"는 여기서 본다.
 */
class DocumentStorageTest {

    private static final byte[] PDF = "%PDF-1.7 body".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path root;

    private DocumentStorage storage() {
        return new DocumentStorage(root.toString());
    }

    @Test
    @DisplayName("사업별 폴더 아래 uuid 이름으로 쓴다. 원본 파일명은 경로에 없다")
    void 사업별_폴더에_uuid로_쓴다() {
        DocumentStorage storage = storage();

        DocumentStorage.Stored stored = storage.save(3L, PDF);

        assertThat(stored.path()).startsWith("3/").endsWith(".pdf");
        assertThat(stored.path()).doesNotContain("출결", " ");
        assertThat(stored.size()).isEqualTo(PDF.length);
        assertThat(Files.exists(root.resolve(stored.path()))).isTrue();
    }

    @Test
    @DisplayName("쓴 내용이 그대로 들어간다")
    void 쓴_내용이_그대로다() throws IOException {
        DocumentStorage storage = storage();

        DocumentStorage.Stored stored = storage.save(3L, PDF);

        assertThat(Files.readAllBytes(root.resolve(stored.path()))).isEqualTo(PDF);
    }

    @Test
    @DisplayName("같은 내용이면 해시가 같고 다르면 다르다")
    void 해시는_내용을_따른다() {
        DocumentStorage storage = storage();

        DocumentStorage.Stored first = storage.save(3L, PDF);
        DocumentStorage.Stored same = storage.save(3L, PDF);
        DocumentStorage.Stored other = storage.save(3L,
                "%PDF-1.7 다른 내용".getBytes(StandardCharsets.UTF_8));

        assertThat(first.hash()).isEqualTo(same.hash());
        assertThat(first.hash()).isNotEqualTo(other.hash());
        // 내용이 같아도 경로는 다르다. 파일을 바꿀 때 이전 파일을 덮지 않아야 한다(DOC06)
        assertThat(first.path()).isNotEqualTo(same.path());
    }

    @Test
    @DisplayName("지우면 파일이 사라진다")
    void 지우면_사라진다() {
        DocumentStorage storage = storage();
        DocumentStorage.Stored stored = storage.save(3L, PDF);

        storage.delete(stored.path());

        assertThat(Files.exists(root.resolve(stored.path()))).isFalse();
    }

    @Test
    @DisplayName("없는 파일을 지워도 조용히 넘어간다")
    void 없는_파일은_조용히_넘어간다() {
        DocumentStorage storage = storage();

        // DOC08을 두 번 불러도 204여야 한다. 여기서 터지면 그게 깨진다
        assertThatCode(() -> storage.delete("3/없는파일.pdf")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("기준 폴더를 벗어나는 경로는 거부한다")
    void 기준_폴더를_벗어나면_거부한다() {
        DocumentStorage storage = storage();

        assertThatThrownBy(() -> storage.resolve("../secret.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.resolve("3/../../secret.pdf"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("벗어나는 경로를 지우라고 해도 터지지 않는다. 부르는 쪽 작업을 막지 않는다")
    void 벗어나는_경로_삭제는_터지지_않는다() {
        DocumentStorage storage = storage();

        assertThatCode(() -> storage.delete("../secret.pdf")).doesNotThrowAnyException();
    }
}