package com.axportal.document;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 파일 삭제를 트랜잭션 결과에 묶는다.
 *
 * 디스크는 트랜잭션이 되돌려 주지 않는다. DB와 어긋나지 않게 커밋 결과를 보고 지운다.
 *
 * 서비스 안에 두지 않고 빈으로 뺀 이유는 확인 때문이다. afterCommit은 롤백으로 끝나는
 * 테스트에서 불리지 않아, 서비스 안에 있으면 "지우라고 등록했는지"를 볼 방법이 없다.
 * 여기로 빼면 서비스 테스트는 이 빈에 무엇을 넘겼는지 보고, 실제로 지워지는지는
 * DocumentStorage를 직접 보는 테스트가 맡는다.
 */
@Component
@RequiredArgsConstructor
public class DocumentFileCleanup {

    private final DocumentStorage documentStorage;

    /**
     * 커밋이 끝난 뒤에 지운다. DOC07 삭제와 DOC08 파일 제거에 쓴다.
     *
     * 트랜잭션 안에서 지우면 커밋이 깨졌을 때 행은 남고 파일만 사라진다. 그 행은
     * 가리킬 파일이 없어 내려받기가 깨지고 되돌릴 방법도 없다. 커밋 뒤로 미루면
     * 실패했을 때 행과 파일이 함께 남아 같은 요청을 다시 보내 정리할 수 있다.
     */
    public void afterCommit(String path) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            documentStorage.delete(path);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        documentStorage.delete(path);
                    }
                });
    }

    /**
     * 커밋이 깨지면 지운다. DOC04 등록에 쓴다.
     *
     * 파일을 먼저 쓰고 행을 나중에 넣는 순서라, 저장이나 감사 로그나 커밋이 실패하면
     * 아무도 가리키지 않는 파일이 디스크에 남는다. 행이 없으니 DOC07·DOC08로도
     * 지울 수 없다. 개인정보가 든 파일이 그렇게 남는 쪽이 더 아프다.
     */
    public void ifRolledBack(String path) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            documentStorage.delete(path);
                        }
                    }
                });
    }
}