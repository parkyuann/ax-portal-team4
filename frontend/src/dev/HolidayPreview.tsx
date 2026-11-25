import { useRef, useState } from 'react';
import { Alert, Button, Card, Checkbox, Form, Input, Modal, Select, Table } from 'antd';
import dayjs from 'dayjs';
import { CalendarDateField, FeedbackState, StatusTag } from '../shared/design-system/index.ts';
import { deleteHoliday, readHolidays, validHolidayDate, writeHoliday } from './holidayMock.ts';
import type { Holiday } from './holidayMock.ts';
import { calculatePreviewDeadline } from './courseRegistrationResult.ts';
import { usePreviewLoadState } from './usePreviewLoadState.ts';

export function HolidayPreview() {
  const [rows, setRows] = useState(() => readHolidays(sessionStorage));
  const [year, setYear] = useState(2026);
  const [source, setSource] = useState('ALL');
  const [editing, setEditing] = useState<string>();
  const [deleting, setDeleting] = useState<Holiday>();
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [form] = Form.useForm();
  const { scenario, retry } = usePreviewLoadState('holidayState');
  const result = calculatePreviewDeadline('2026-10-09', 0);
  const visible = scenario === 'empty' ? [] : rows.filter(row => row.date.startsWith(String(year)) && (source === 'ALL' || row.source === source));
  async function mutate(action: () => void) {
    if (lock.current) return;
    lock.current = true; setBusy(true); setError(''); setNotice('');
    try {
      await new Promise(resolve => setTimeout(resolve, 350));
      action(); setRows(readHolidays(sessionStorage)); setNotice('변경 내용을 저장했습니다. 적용 정책: 미완료 할 일의 마감은 다시 계산되고, 완료된 할 일은 바뀌지 않습니다. 자동 재계산은 API 연동 시 적용 예정입니다.');
    } catch (cause) { setError(cause instanceof Error ? cause.message : '변경에 실패했습니다.'); }
    finally { lock.current = false; setBusy(false); }
  }
  return <div className="grid min-w-0 gap-6 [&_.ant-card]:min-w-0 [&_.ant-card]:rounded-xl [&_.ant-card]:bg-(--ds-workspaceSurface) [&_.ant-card-head-title]:text-lg [&_.ant-card-head-title]:font-bold [&_.ant-table-wrapper]:mt-5 [&_.ant-table-wrapper]:overflow-hidden [&_.ant-table-wrapper]:rounded-lg [&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-tbody_td]:text-sm">
    <div className="order-last grid items-start gap-6 md:grid-cols-2"><Card title="외부 공휴일 API 연동"><StatusTag tone="warning">연동 설정 대기</StatusTag><span className="ml-2 text-xs text-(--ds-secondary)">특정 외부 제공사 미확정</span><label className="mb-2 mt-5 block font-semibold">API 연동 설정</label><Input readOnly value="제공사·엔드포인트 확정 후 설정" /><p className="ds-muted">API 출처 항목도 고정 예시 데이터입니다. 실제 자동 수집은 하지 않습니다.</p></Card><Card className="[&_.ant-card-body]:grid [&_.ant-card-body]:gap-4 [&_p]:m-0" title="영업일 마감 당김"><Checkbox checked onChange={() => {}} aria-readonly="true">주말 및 공휴일·등록 휴무일을 비영업일로 사용</Checkbox><p>원계산일이 비영업일이면 직전 영업일로 당깁니다.</p><p className="ds-muted">원계산일·최종 기한·당김 사유 기록</p><Alert className="bg-(--ds-brandTintOnSurface)!" type="warning" showIcon title="API 미연동 상태입니다. 자동 수집 완료로 표시하지 않습니다." /></Card></div>
    {error && <Alert type="error" showIcon title={error} />}{notice && <Alert type="success" title={notice} />}
    <div className="grid items-start gap-6 min-[1500px]:grid-cols-[minmax(0,2fr)_minmax(260px,1fr)]"><div className="grid min-w-0 gap-6"><Card title="공휴일·휴무일 목록" extra={`${year}년 · 초안 예시`}>
      <div className="ds-row"><Select aria-label="조회 연도" value={year} onChange={setYear} options={Array.from({length:101},(_,i)=>({value:2000+i,label:`${2000+i}년`}))} /><Select aria-label="출처 필터" value={source} onChange={setSource} options={[{value:'ALL',label:'전체 출처'},{value:'API',label:'공휴일 예시'},{value:'MANUAL',label:'수동 등록'}]} /></div>
      {scenario === 'loading' || scenario === 'error' ? <FeedbackState state={scenario} title={scenario === 'error' ? '공휴일을 불러오지 못했습니다.' : undefined} onRetry={retry} /> : !visible.length ? <FeedbackState state="empty" title="조회 결과가 없습니다." /> : <Table<Holiday> rowKey="id" dataSource={visible} pagination={false} scroll={{x:580}} columns={[
        {title:'날짜',dataIndex:'date'}, {title:'공휴일 / 휴무일',render:(_,row)=><><strong>{row.name}</strong><div className="ds-muted">{row.source === 'API' ? '공휴일' : '회사 휴무일'}</div></>},
        {title:'출처',render:(_,row)=><StatusTag>{row.source === 'API' ? 'API 예시' : '수동 등록'}</StatusTag>},
        {title:'적용 범위',render:()=> '사업 전체'},
        {title:'관리',render:(_,row)=>row.source === 'MANUAL' ? <div className="ds-row"><Button disabled={busy} size="small" onClick={()=>{setEditing(row.id);form.setFieldsValue({...row,reason:row.reason ?? '',confirmed:true});setError('');}}>수정</Button><Button danger disabled={busy} size="small" onClick={()=>setDeleting(row)}>삭제</Button></div> : '조회 전용'},
      ]} />}
      <p className="ds-muted">표시 {visible.length}건 · 목업 데이터는 현재 브라우저 세션에 저장됩니다.</p>
    </Card><Card title="기한 조정 미리보기"><div className="grid grid-cols-[1fr_auto_1fr] items-center gap-3 [&_p]:text-xs [&_p]:text-(--ds-secondary)"><div><p>원계산일</p><strong>{result.rawDate}</strong><p>한글날 · 공휴일</p></div><span>→</span><div><p>직전 영업일</p><strong>{result.dueDate}</strong><p>{result.reason}</p></div></div></Card></div>
    <Card title={editing ? '휴무일 변경' : '휴무일 수동 등록'}><Form form={form} layout="vertical" initialValues={{confirmed:true}} disabled={busy} onFinish={values=>void mutate(()=>{writeHoliday(sessionStorage,{...values,id:editing},new URLSearchParams(location.search).get('holidaySave')==='error');setEditing(undefined);form.resetFields();})}>
      <Form.Item name="name" label="휴무일명" rules={[{required:true,whitespace:true,message:'휴무일명을 입력해 주세요.'}]}><Input /></Form.Item>
      <Form.Item name="date" label="날짜" rules={[{validator:(_,value)=>validHolidayDate(value ?? '') ? Promise.resolve() : Promise.reject(new Error('2000~2100년의 올바른 날짜를 입력해 주세요.'))}]}><CalendarDateField className="w-full" minDate={dayjs("2000-01-01")} maxDate={dayjs("2100-12-31")} /></Form.Item>
      <Form.Item name="reason" label="등록 사유"><Input.TextArea rows={3} /></Form.Item>
      <Form.Item name="confirmed" valuePropName="checked" rules={[{validator:(_,value)=>value ? Promise.resolve() : Promise.reject(new Error('마감 계산 사용을 확인해 주세요.'))}]}><Checkbox>마감일 계산에 사용할 휴무일로 등록</Checkbox></Form.Item>
      <div className="ds-row justify-end">{editing && <Button onClick={()=>{setEditing(undefined);form.resetFields();}}>취소</Button>}<Button type="primary" htmlType="submit" loading={busy}>{editing ? '변경 저장' : '휴무일 등록'}</Button></div>
    </Form><p className="ds-muted">공휴일·회사 휴무일 변경 시 미완료 할 일의 마감은 다시 계산되고, 완료된 할 일은 바뀌지 않습니다. 자동 재계산은 API 연동 시 적용 예정입니다.</p></Card></div>
    <Modal title="휴무일 삭제" open={!!deleting} okText="삭제" cancelText="취소" confirmLoading={busy} cancelButtonProps={{disabled:busy}} closable={!busy} mask={{closable:!busy}} onCancel={()=>{if(!busy)setDeleting(undefined);}} onOk={()=>void mutate(()=>{deleteHoliday(sessionStorage,deleting!.id);setDeleting(undefined);if(editing===deleting!.id){setEditing(undefined);form.resetFields();}})}><p>{deleting?.date} · {deleting?.name}을 삭제하시겠습니까?</p></Modal>
  </div>;
}
