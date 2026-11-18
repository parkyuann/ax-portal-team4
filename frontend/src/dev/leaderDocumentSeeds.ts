import type { LeaderDocument, DocumentPreviewPage } from '../features/leader/leaderDocuments.ts';

export const leaderDocumentSeeds: LeaderDocument[] = Array.from({ length: 5 }, (_, index) => ({
  id: `leader-document-${index + 1}`, businessId: 'business-1', title: `예시 문서 ${index + 1}`, typeId: `document-type-${index % 2 + 1}`,
  effectiveDate: '2026-11-01', sourceType: 'FILE', url: null, fileName: `example-document-${index + 1}.pdf`, fileSize: null, pageCount: 6,
  indexStatus: 'READY', fileReplacedAt: null, fileRemovedAt: null, active: true, version: 1, createdAt: '2026-11-01T00:00:00Z',
}));
export const leaderDocumentPresentation = Object.fromEntries(leaderDocumentSeeds.map((doc, index) => [doc.id, {
  description: '업무에 필요한 기준과 처리 절차를 정리한 예시 문서입니다.', icon: index,
  pages: Array.from({ length: 6 }, (_, page): DocumentPreviewPage => ({
    heading: `제 ${page + 1}장 예시 업무 안내`,
    sections: [
      { title: `${page + 1}.1 업무 확인`, lines: ['이 문서는 리더 화면의 문서 열람 기능을 확인하기 위한 예시 자료입니다.', '업무를 시작하기 전에 담당 과정과 적용 범위를 확인합니다.', '자료를 대조한 뒤 처리 결과와 확인할 사항을 기록합니다.'] },
      { title: `${page + 1}.2 처리 기록`, lines: ['담당자는 완료 제출 시 처리 내역을 메모로 남깁니다.', '리더는 제출된 내용을 검토하고 확인 결과를 기록합니다.', '기존 처리 기록은 완료가 취소된 경우에도 보존합니다.'] },
    ],
  })),
}]));
