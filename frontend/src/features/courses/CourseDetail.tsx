import { Button, Card, Collapse, Descriptions, Progress, Result } from 'antd';
import { CourseTaskPanel } from './CourseTaskPanel.tsx';
import type { PreviewCourse } from '../../dev/coursePreviewStore.ts';
import type { CourseTask, OneOffInput } from '../../dev/courseDetailTasks.ts';
import { FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import type { CourseListRow } from './CourseList.tsx';
import { courseLengthDetail } from './courseLength.ts';

export type CourseDetailRecord = CourseListRow & {
  capacity: number;
  lengthType: 'LONG' | 'SHORT';
  assignmentGroups: { areaName: string; names: string[] }[];
  oneOffTasks?: CourseTask[];
};

type CourseDetailResult = {status: 200; course: CourseDetailRecord } | { status: 403 | 404 };

export function CourseDetail({ result, listHref, editHref, state = 'ready', onRetry, onSave }: {
  result: CourseDetailResult;
  listHref: string;
  editHref: string;
  state?: 'ready' | 'loading' | 'error' | 'empty';
  onRetry?: () => void;
  onSave?: (input: OneOffInput, requestId: string) => Promise<PreviewCourse>;
}) {
  if (state === 'loading' || state === 'error') return <section className="course-detail"><Button href={listHref}>목록으로</Button><FeedbackState state={state} title={state === 'loading' ? '과정 상세를 불러오는 중입니다.' : '과정 상세를 조회하지 못했습니다.'} onRetry={onRetry} /></section>;
  if (result.status !== 200) {
    return <Card><Result status={String(result.status) as '403' | '404'}
      title={result.status === 403 ? '과정에 접근할 권한이 없습니다.' : '과정을 찾을 수 없습니다.'}
      subTitle={result.status === 403 ? '접근 범위를 확인해 주세요.' : '과정이 삭제되었거나 주소가 올바르지 않을 수 있습니다.'}
      extra={<Button href={listHref}>목록으로</Button>} /></Card>;
  }

  const { course } = result;
  const oneOffCount = course.oneOffTasks?.length ?? 0;
  return <section className="course-detail"><header className="course-detail-heading"><div><h1>과정 상세·단계 / 일회성 할 일</h1><p className="ds-muted">과정별 배정과 자동 생성 현황을 확인하고 추가 업무를 관리합니다.</p></div>
    <div className="flex flex-wrap gap-2"><Button href={listHref}>목록으로</Button><Button href={editHref}>과정 정보 수정</Button></div>
  </header><Card title={course.name} extra={course.externalKey}>
    <div className="course-detail-overview"><div><StatusTag tone={course.status === 'ONGOING' ? 'success' : 'neutral'} lightProgress={course.status === 'ONGOING'}>{course.status === 'ONGOING' ? '운영 중' : course.status === 'ENDED' ? '종료' : '개강 예정'}</StatusTag><p>{course.startDate} ~ {course.endDate} · {course.orgUnitName}</p><p className="ds-muted">{course.assignmentGroups.map(group => `${group.areaName} ${group.names.join(' · ')}`).join(' · ') || '담당자 미배정'}</p></div><div><strong>목업 템플릿 v1 · 자동 생성 {course.totalTasks - oneOffCount}건</strong><p className="ds-muted">완료 {course.completedTasks} / {course.totalTasks}건 · 일회성 추가 {oneOffCount}건</p><Progress percent={course.totalTasks ? Math.round(course.completedTasks / course.totalTasks * 100) : 0} showInfo={false} /></div></div>
    <Collapse ghost className="course-detail-metadata" items={[{ key: 'metadata', label: '과정 기본 정보 더 보기', children: <Descriptions size="small" column={{ xs: 1, sm: 3 }} items={[
      { key: 'externalKey', label: '외부 키', children: course.externalKey },
      { key: 'org', label: '조직 단위', children: course.orgUnitName },
      { key: 'start', label: '시작일', children: course.startDate },
      { key: 'end', label: '종료일', children: course.endDate },
      { key: 'progress', label: '완료 / 전체', children: course.completedTasks + ' / ' + course.totalTasks },
      { key: 'capacity', label: '정원', children: course.capacity },
      { key: 'length', label: '과정 유형', children: courseLengthDetail(course) },
      { key: 'assignees', label: '영역별 담당자', span: 'filled', children: course.assignmentGroups.length
        ? <ul>{course.assignmentGroups.map(group => <li key={group.areaName}>{group.areaName}: {group.names.join(' · ')}</li>)}</ul>
        : '미배정' },
    ]} /> }]} />
  </Card>{onSave && <CourseTaskPanel course={course as PreviewCourse} empty={state === 'empty'} onSave={onSave} />}</section>;
}
