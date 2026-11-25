import { useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Form, Input, Select, Table, Tabs } from 'antd';
import { courseStages, courseTasks, type CourseTask, type OneOffInput } from '../../dev/courseDetailTasks.ts';
import type { PreviewCourse } from '../../dev/coursePreviewStore.ts';
import { users } from './courseWrite.ts';
import { CalendarDateField, FeedbackState, StatusTag } from '../../shared/design-system/index.ts';
import { TaskDetailDialog } from '../tasks/TaskDetailDialog.tsx';
import { formatTaskDate } from '../tasks/taskDates.ts';
import { isCompleted, isProgressStatus } from '../tasks/taskStatus.ts';
import infoIcon from './assets/result-info.svg';
import './course-detail.css';

export function CourseTaskPanel({ course, empty, onSave }: { course: PreviewCourse; empty?: boolean; onSave: (input: OneOffInput, requestId: string) => Promise<PreviewCourse> }) {
  const [form] = Form.useForm<OneOffInput>();
  const [stage, setStage] = useState(courseStages[1]);
  const [tab, setTab] = useState('tasks');
  const [selected, setSelected] = useState<CourseTask>();
  const [busy, setBusy] = useState(false);
  const running = useRef(false);
  const requestId = useRef<string | null>(null);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState<CourseTask>();
  const tasks = empty ? (success ? course.oneOffTasks ?? [] : []) : courseTasks(course);
  const date = Form.useWatch('dueDate', form);
  const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date());
  async function submit(input: OneOffInput) {
    if (running.current) return;
    running.current = true; setBusy(true); setError(''); setSuccess(undefined);
    requestId.current ??= 'one-off-' + crypto.randomUUID();
    try {
      const updated = await onSave(input, requestId.current);
      const created = updated.oneOffTasks!.find(task => task.id === requestId.current)!;
      setSuccess(created); setStage(input.stage); setTab('tasks'); form.resetFields(); requestId.current = null;
    } catch (reason) { setError(reason instanceof Error ? reason.message : '저장하지 못했습니다. 다시 시도해 주세요.'); }
    finally { running.current = false; setBusy(false); }
  }
  const list = tasks.filter(task => task.stage === stage);
  return <>
    <Tabs activeKey={tab} onChange={setTab} items={[
      { key: 'tasks', label: '단계별 할 일' }, { key: 'assignees', label: '담당자 배정' }, { key: 'deadlines', label: '마감일 계산 이력' },
    ]} />
    {tab === 'assignees' ? <Card title="담당자 배정">{course.assignmentGroups.length ? course.assignmentGroups.map(group => <p key={group.areaName}>{group.areaName} · {group.names.join(' · ')}</p>) : <FeedbackState state="empty" title="배정된 담당자가 없습니다." />}</Card> : tab === 'deadlines' ? <Card title="마감일 계산 이력"><Table<CourseTask> rowKey="id" dataSource={tasks} scroll={{ x: 660 }} columns={[
      { title: '할 일', dataIndex: 'title' }, { title: '원계산일', dataIndex: 'rawDate' }, { title: '최종 기한', dataIndex: 'dueDate' }, { title: '당김 사유', dataIndex: 'shiftReason' },
    ]} /></Card> : <div className="course-detail-columns"><div className="course-detail-stack">
      <Card title="운영 단계" extra={<span className="ds-muted">F29 · 권장</span>}><div className="ds-row" role="group" aria-label="운영 단계 선택">{[...new Set([...courseStages, ...tasks.map(task => task.stage)])].map(name => {
        const group = tasks.filter(task => task.stage === name);
        return <Button key={name} type={stage === name ? 'primary' : 'default'} aria-pressed={stage === name} onClick={() => setStage(name)}>{name} · {group.filter(isCompleted).length}/{group.length}</Button>;
      })}</div></Card>
      <Card title={stage} extra={<span className="ds-muted">자동 생성 {list.filter(task => task.source === 'generated').length}건 · 일회성 {list.filter(task => task.source === 'one-off').length}건</span>}>
        {list.length ? <Table<CourseTask> rowKey="id" dataSource={list} pagination={{ pageSize: 5, showSizeChanger: false }} scroll={{ x: 580 }} rowClassName={task => !isCompleted(task) && task.dueDate && task.dueDate < today ? 'course-task-overdue' : ''} columns={[
          { title: '할 일', key: 'title', render: (_, task) => <><Button type="link" className="course-task-title" onClick={() => setSelected(task)}>{task.title}</Button><div className="ds-muted">{task.source === 'one-off' ? '일회성 · 과정 한정' : `자동 생성 · ${task.templateVersion ?? '목업 v1'}`}{task.needsReview && ' · 리더 확인 필요'}</div></> },
          { title: '기한', key: 'due', width: 130, render: (_, task) => <><time dateTime={task.dueDate ?? undefined}>{formatTaskDate(task.dueDate)}</time>{task.rawDate !== task.dueDate && <div className="course-deadline-shift" title={task.shiftReason}>원래 {formatTaskDate(task.rawDate)}<br />{task.shiftReason}</div>}</> },
          { title: '담당자', dataIndex: 'assigneeName', width: 110 },
          { title: '상태', width: 110, render: (_, task) => <StatusTag lightProgress={isProgressStatus(task.status) && (isCompleted(task) || !task.dueDate || task.dueDate > today)} todayDeadline={!isCompleted(task) && task.dueDate === today} tone={isCompleted(task) ? 'success' : task.dueDate && task.dueDate < today ? 'danger' : 'neutral'}>{isCompleted(task) ? task.status : task.dueDate && task.dueDate < today ? '마감 지남' : task.dueDate === today ? '오늘 마감' : task.status}</StatusTag> },
        ]} /> : <FeedbackState state="empty" title="할 일이 없습니다." description="선택한 단계에 일회성 할 일을 추가할 수 있습니다." />}
        <p className="ds-muted">템플릿에서 생성된 업무와 이 과정에만 추가한 일회성 업무를 구분합니다.</p>
      </Card>
      <div className="course-detail-notice"><img src={infoIcon} alt="" width="18" height="18" />기한 조정 이력은 원계산일·최종 기한·당김 사유와 함께 과정별로 보존합니다.</div>
    </div><aside className="course-detail-stack"><Card title="추가 할 일 / 단계" extra={<span className="ds-muted">권장</span>}>
      <StatusTag tone="warning">F29 · 과정 한정</StatusTag><p className="course-detail-form-type">◉ 일회성 할 일</p>
      <Form form={form} layout="vertical" onFinish={submit} initialValues={{ stage: courseStages[1], needsReview: false }} disabled={busy} requiredMark>
        <Form.Item name="title" label="할 일명" rules={[{ required: true, whitespace: true, message: '할 일명을 입력해 주세요.' }]}><Input /></Form.Item>
        <Form.Item name="stage" label="단계" rules={[{ required: true, message: '단계를 선택해 주세요.' }]}><Select options={courseStages.map(value => ({ value, label: value }))} /></Form.Item>
        <Form.Item name="assigneeId" label="담당자" rules={[{ required: true, message: '담당자를 선택해 주세요.' }]}><Select options={users} placeholder="담당자 선택" /></Form.Item>
        <Form.Item name="dueDate" label="마감일" rules={[{ required: true, message: '마감일을 입력해 주세요.' }]}><CalendarDateField className="w-full" /></Form.Item>
        {date && <p className="ds-muted">주말·공휴일이면 직전 영업일로 당깁니다.</p>}
        <Form.Item name="needsReview" valuePropName="checked"><Checkbox>리더 확인 필요</Checkbox></Form.Item>
        <Form.Item name="memo" label="메모"><Input.TextArea rows={4} /></Form.Item>
        {error && <Alert type="error" showIcon title={error} description="입력 내용이 유지됩니다. 다시 시도해 주세요." />}
        {success && <Alert type="success" showIcon title="일회성 할 일을 추가했습니다." description={<><span>{success.title} · 최종 기한 {formatTaskDate(success.dueDate)}</span><br /><Button type="link" onClick={() => setSelected(success)}>추가한 할 일 상세 보기</Button></>} />}
        <div className="course-detail-form-actions"><Button disabled={busy} onClick={() => { form.resetFields(); setError(''); setSuccess(undefined); requestId.current = null; }}>취소</Button><Button type="primary" htmlType="submit" loading={busy}>할 일 추가</Button></div>
      </Form>
    </Card><p className="ds-muted">일회성 추가는 공통 템플릿과 다른 과정의 업무를 변경하지 않습니다.</p></aside></div>}
    <TaskDetailDialog task={selected} onClose={() => setSelected(undefined)} />
  </>;
}
