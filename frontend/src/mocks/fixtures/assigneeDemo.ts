import type { AssigneeDemo } from '../../features/assignee/useAssigneeDemo.ts';
import type { LeaderDocument } from '../../features/leader/leaderDocuments.ts';

export function assigneeDate(today: string, days: number) {
  const date = new Date(today + 'T00:00:00Z');
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

export function assigneeDemoData(today: string): AssigneeDemo {
  const date = (days: number) => assigneeDate(today, days);
  return {
    areas: [{ id: 'msw-assignee-area', name: '검증 영역' }],
    courses: [
      { id: 'msw-assignee-course', name: '웹 프론트엔드 과정', startDate: date(-28), endDate: date(28) },
      { id: 'msw-assignee-data', name: '데이터 분석 과정', startDate: date(-14), endDate: date(42) },
      { id: 'msw-assignee-cloud', name: '클라우드 운영 과정', startDate: date(-7), endDate: date(56) },
    ],
    schedules: [
      { id: 'msw-leave', kind: 'leave', startDate: today, endDate: date(1), title: '운영팀 부재 일정 (검증용)' },
      { id: 'msw-holiday', kind: 'holiday', startDate: today, endDate: today, title: '공휴일 표시 예시 (검증용)' },
    ],
    notifications: [
      { id: 'msw-notice-due', kind: 'assigned', title: '오늘 마감인 과정 운영 업무를 확인해 주세요.' },
      { id: 'msw-notice-review', kind: 'approved', title: '제출한 운영 보고서의 리더 확인이 완료되었습니다.' },
      { id: 'msw-notice-doc', kind: 'announcement', title: '업무 문서에 과정 운영 체크리스트가 추가되었습니다.' },
    ],
  };
}

// ASCII를 사용하므로 PDF 오프셋과 문자열 길이가 같다.
export function assigneeSamplePdf(message: string) {
  const content = 'BT /F1 18 Tf 60 760 Td (' + message + ') Tj ET\n';
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Count 1 /Kids [3 0 R] >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>',
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    '<< /Length ' + content.length + ' >>\nstream\n' + content + 'endstream',
  ];
  let pdf = '%PDF-1.4\n';
  const offsets = objects.map((object, index) => {
    const offset = pdf.length;
    pdf += (index + 1) + ' 0 obj\n' + object + '\nendobj\n';
    return String(offset).padStart(10, '0') + ' 00000 n \n';
  });
  return pdf + 'xref\n0 6\n0000000000 65535 f \n' + offsets.join('')
    + 'trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n' + pdf.length + '\n%%EOF\n';
}

export function assigneeDemoDocuments(businessId: string, today: string) {
  return [
    { title: '과정 운영 체크리스트', text: 'Confirm course dates and responsibilities.' },
    { title: '완료 제출 및 검토 안내', text: 'Check the deadline and submit a completion memo.' },
    { title: '담당자 인계 가이드', text: 'Record open tasks and their next actions.' },
  ].map(({ title, text }, index) => {
    const pdf = assigneeSamplePdf(text);
    const document: LeaderDocument = {
      id: 'msw-assignee-doc-' + (index + 1), businessId, title, typeId: 'msw-guide', effectiveDate: today,
      sourceType: 'FILE', url: null, fileName: 'assignee-guide-' + (index + 1) + '.pdf', fileSize: pdf.length, pageCount: 1,
      indexStatus: 'READY', fileReplacedAt: null, fileRemovedAt: null, active: true, version: 1,
      createdAt: today + 'T09:00:00+09:00',
    };
    return { document, pdf };
  });
}
