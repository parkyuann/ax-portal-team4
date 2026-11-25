import { StatusTag } from '../../shared/design-system/index.ts';
import { useEffect, useState } from 'react';
import { Button, Card, Table } from 'antd';
import { FeedbackState } from '../../shared/design-system/index.ts';
import { readPreviewCourses, type PreviewCourse } from '../../dev/coursePreviewStore.ts';
import { resolveCourse } from '../../dev/coursePreview.ts';
import { usePreviewLoadState } from '../../dev/usePreviewLoadState.ts';
import { formatTaskDate } from '../tasks/taskDates.ts';
import { areas } from './courseWrite.ts';
import type { RegistrationTask } from '../../dev/courseRegistrationResult.ts';
import infoIcon from './assets/result-info.svg';
import './course-registration-result.css';

export function CourseRegistrationResult({ businessId, courseId, detailHref, listHref }: {
  businessId: string; courseId: string; detailHref: string; listHref: string;
}) {
  const { scenario, retry } = usePreviewLoadState('resultState');
  const [loaded, setLoaded] = useState<{ course?: PreviewCourse; error?: string }>();
  useEffect(() => {
    setLoaded(undefined);
    const timer = window.setTimeout(() => {
      try {
        const result = resolveCourse(readPreviewCourses(sessionStorage), businessId, courseId);
        if (result.status !== 200) setLoaded({ error: result.status === 403 ? '이 과정에 접근할 수 없습니다.' : '등록 결과를 찾을 수 없습니다.' });
        else if (!result.course.registrationTasks) setLoaded({ error: '이 과정의 등록 결과 기록이 없습니다.' });
        else setLoaded({ course: result.course });
      } catch { setLoaded({ error: '등록 결과를 조회하지 못했습니다.' }); }
    }, 400);
    return () => clearTimeout(timer);
  }, [businessId, courseId, scenario]);
  return <CourseRegistrationResultView course={loaded?.course} state={scenario === 'loading' || !loaded ? 'loading' : scenario} error={loaded?.error} onRetry={retry} detailHref={detailHref} listHref={listHref} />;
}

export function CourseRegistrationResultView({ course, state = 'ready', error: loadError, onRetry, detailHref, listHref }: {
  course?: PreviewCourse; state?: 'ready' | 'loading' | 'error' | 'empty'; error?: string; onRetry: () => void; detailHref: string; listHref: string;
}) {
  const tasks = state === 'empty' ? [] : course?.registrationTasks ?? [];
  const assigned = tasks.filter(task => task.assignees.length).length;
  const error = state === 'error' ? '등록 결과를 조회하지 못했습니다.' : loadError;
  return <section className="course-result">
    <header className="course-result-heading"><div><h1>등록 적용·마감일 결과</h1><p className="ds-muted">단건 등록으로 생성된 할 일과 마감일 계산·담당자 배정 결과입니다.</p></div><div className="ds-row"><Button href={listHref}>목록으로</Button>{course && <Button type="primary" href={detailHref}>과정 상세로</Button>}</div></header>
    {state === 'loading' ? <FeedbackState state="loading" title="등록 결과를 불러오는 중입니다." /> : error ? <FeedbackState state="error" title={error} description="과정을 다시 등록하지 않고 결과만 다시 조회합니다." onRetry={onRetry} /> : course && <>
      <div className="course-result-success" role="status"><img src={infoIcon} alt="" width="18" height="18" /><span>{course.name} 등록 완료 · 목업 템플릿 v1 기반 할 일 {tasks.length}개를 생성했습니다.</span></div>
      <div className="course-result-metrics">{[
        ['생성된 할 일', tasks.length, '목업 템플릿 v1'], ['기한 당김', tasks.filter(task => task.shiftedDays).length, '사유 저장'], ['담당자 배정', assigned, '공동 담당 포함'], ['미배정', tasks.length - assigned, '담당자 확인'],
      ].map(([label, value, note]) => <Card key={label}><p className="ds-muted">{label}</p><div className="course-result-number"><strong>{value}</strong><span className="ds-muted">{note}</span></div></Card>)}</div>
      <div className="course-result-pair"><Card title="적용 정보"><strong>{course.name} · {course.externalKey}</strong><p className="ds-muted">{course.startDate} ~ {course.endDate} · {course.orgUnitName}</p><p className="ds-muted">단건 등록 · {course.lengthType === 'LONG' ? '장기' : '단기'} · 정원 {course.capacity}명</p></Card><Card title="배정 결과">{course.assignmentGroups.map(group => <p key={group.areaName}>{group.areaName} · {group.names.join(' · ')} · {tasks.filter(task => task.areaId === areas.find(area => area.label === group.areaName)?.value).length}건</p>)}<StatusTag tone={assigned === tasks.length ? 'success' : 'progress'}>{tasks.length - assigned ? `미배정 ${tasks.length - assigned}건 · 담당자를 확인해 주세요.` : '담당자 배정 결과 저장'}</StatusTag></Card></div>
      <Card title="마감일 계산 결과" extra={`전체 ${tasks.length}건`}>
        {tasks.length ? <Table<RegistrationTask> rowKey="id" dataSource={tasks} pagination={{ pageSize: 5, showSizeChanger: false }} scroll={{ x: 860 }} columns={[
          { title: '할 일 / 기준', key: 'title', render: (_, task) => <div><strong>{task.title}</strong><div>{task.baseLabel} {formatTaskDate(task.baseDate)} · D{task.offset < 0 ? task.offset : '+' + task.offset}</div></div> },
          { title: '원계산일', dataIndex: 'rawDate', render: date => date.slice(0, 4) + '.' + formatTaskDate(date), width: 140 },
          { title: '최종 기한', key: 'due', width: 140, render: (_, task) => <span className={task.shiftedDays ? 'course-result-shifted' : ''}>{task.dueDate.slice(0, 4)}.{formatTaskDate(task.dueDate)}</span> },
          { title: '당김 사유 · 저장됨', dataIndex: 'reason', width: 240 },
          { title: '담당자', key: 'assignees', render: (_, task) => task.assignees.join(' · ') || '미배정' },
        ]} /> : <FeedbackState state="empty" title="생성된 할 일이 없습니다." description="과정 등록은 완료되었습니다. 적용할 템플릿을 확인해 주세요." />}
        <p className="ds-muted course-result-note">각 기록에 템플릿 버전·기준일·오프셋·원계산일·최종 기한·당김 사유·담당자를 함께 저장합니다. 휴일은 개발용 예시 데이터입니다.</p>
      </Card>
      <div className="course-result-pair"><Card title="주말·공휴일인 경우"><p className="ds-muted">계산일의 직전 영업일까지 당김 → 사유 기록 및 저장 → 담당자 배정</p></Card><Card title="영업일인 경우"><p className="ds-muted">계산일을 그대로 최종 기한으로 지정 → 담당자 배정</p></Card></div>
    </>}
  </section>;
}
