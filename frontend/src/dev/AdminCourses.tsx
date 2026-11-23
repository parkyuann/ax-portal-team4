import { useCallback, useEffect, useState } from 'react';
import { Alert, Button, Card, Descriptions, Input, Modal, Table, Tabs } from 'antd';
import { request } from '../features/auth/authApi.ts';
import { previewCourseSchedule } from '../features/courses/courseSchedulePreview.ts';
import { CourseForm } from '../features/courses/CourseForm.tsx';
import type { CourseFields } from '../features/courses/courseWrite.ts';
import { leaderApi, queryString } from '../features/leader/leaderApi.ts';
import type { Page } from '../features/leader/leaderApi.ts';
import { reportCard, reportTable } from './ReportLayout.tsx';
import { kstDate } from './complianceReport.ts';
import { FeedbackState } from '../shared/design-system/index.ts';

type Course = CourseFields & { id: string; externalKey: string; version: number };
type Option = { value: string; label: string };
type Lookup = { areas: Option[]; organizations: Option[]; users: Option[]; orgLeaders: Record<string, string[]>; areaLeaders: Record<string, string[]> };
const pageSize = 5;
const statuses = [
  { key: 'ALL', label: '전체' }, { key: 'ONGOING', label: '운영 중' },
  { key: 'UPCOMING', label: '개강 예정' }, { key: 'ENDED', label: '종료' },
] as const;

export function AdminCourses({ businessId, onImport }: { businessId: string; onImport?: () => void }) {
  const [page, setPage] = useState(1);
  const [status, setStatus] = useState('ALL');
  const [counts, setCounts] = useState<Record<string, number>>();
  const [query, setQuery] = useState('');
  const [result, setResult] = useState<Page<Course>>();
  const [selected, setSelected] = useState<string>();
  const [detail, setDetail] = useState<Course>();
  const [mode, setMode] = useState<'create' | 'edit'>();
  const [lookup, setLookup] = useState<Lookup>();
  const [error, setError] = useState(false);
  const [detailError, setDetailError] = useState(false);
  const [lookupError, setLookupError] = useState(false);
  const [revision, reload] = useState(0);
  const [detailRevision, reloadDetail] = useState(0);
  const [lookupRevision, reloadLookup] = useState(0);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    const controller = new AbortController();
    setError(false);
    setResult(undefined);
    request<Page<Course>>('/courses?' + queryString({ businessId, q: query, status: status === 'ALL' ? undefined : status, page, size: pageSize }), { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setResult(data); })
      .catch(() => { if (!controller.signal.aborted) setError(true); });
    return () => controller.abort();
  }, [businessId, query, status, page, revision]);

  useEffect(() => {
    const controller = new AbortController();
    setCounts(undefined);
    void Promise.all(statuses.map(async item => {
      const result = await request<Page<Course>>('/courses?' + queryString({ businessId, status: item.key === 'ALL' ? undefined : item.key, page: 1, size: 1 }), { signal: controller.signal });
      return [item.key, result.totalElements] as const;
    })).then(values => { if (!controller.signal.aborted) setCounts(Object.fromEntries(values)); }).catch(() => {});
    return () => controller.abort();
  }, [businessId, revision]);

  useEffect(() => {
    if (!selected) return;
    const controller = new AbortController();
    setDetail(undefined);
    setDetailError(false);
    request<Course>('/courses/' + encodeURIComponent(selected), { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setDetail(data); })
      .catch(() => { if (!controller.signal.aborted) setDetailError(true); });
    return () => controller.abort();
  }, [selected, detailRevision]);

  useEffect(() => {
    if (!mode) return;
    const controller = new AbortController();
    setLookupError(false);
    setLookup(undefined);
    async function load() {
      const [orgs, areas, first] = await Promise.all([
        leaderApi.lookups('org-units', businessId, controller.signal),
        leaderApi.lookups('areas', businessId, controller.signal),
        leaderApi.users({ status: 'ACTIVE', page: 1, size: 100 }, controller.signal),
      ]);
      const users = [...first.items];
      for (let page = 2; page <= first.totalPages; page += 1) {
        const next = await leaderApi.users({ status: 'ACTIVE', page, size: 100 }, controller.signal);
        users.push(...next.items);
      }
      if (controller.signal.aborted) return;
      const organizationIds = new Set(orgs.items.map(item => item.id));
      const options = (items: { id: string; name: string }[]) => items.map(item => ({ value: item.id, label: item.name }));
      const orgLeaders: Record<string, string[]> = {}, areaLeaders: Record<string, string[]> = {};
      for (const user of users) for (const role of user.roles) {
        if (role.role !== 'LEADER' || role.businessId !== businessId || !role.scopeId) continue;
        if (role.scopeType === 'ORG_UNIT') (orgLeaders[role.scopeId] ??= []).push(user.name);
        if (role.scopeType === 'AREA') (areaLeaders[role.scopeId] ??= []).push(user.name);
      }
      setLookup({
        orgLeaders, areaLeaders,
        organizations: options(orgs.items.filter(item => item.active || detail?.orgUnitId === item.id)),
        areas: options(areas.items.filter(item => item.active || detail?.assignees.some(group => group.areaId === item.id))),
        users: options(users.filter(item => (item.orgUnitId && organizationIds.has(item.orgUnitId)) || item.roles.some(role => role.businessId === businessId))),
      });
    }
    void load().catch(() => { if (!controller.signal.aborted) setLookupError(true); });
    return () => controller.abort();
  }, [businessId, mode, detail, lookupRevision]);

  const onPreview = useCallback((fields: CourseFields, signal: AbortSignal) => previewCourseSchedule(businessId, fields, signal), [businessId]);

  async function checkExternalKey(key: string) {
    for (let page = 1; ; page += 1) {
      const result = await request<Page<Course>>('/courses?' + queryString({ businessId, q: key, page, size: 100 }));
      if (result.items.some(row => row.externalKey === key)) return true;
      if (page >= result.totalPages) return false;
    }
  }

  const activeCourse = mode === 'edit' ? detail : undefined;
  const listUrl = new URL(location.href);
  listUrl.searchParams.delete('courseId');
  listUrl.searchParams.delete('mode');

  if (mode) {
    if (lookupError) return <FeedbackState state="error" onRetry={() => reloadLookup(value => value + 1)} />;
    if (!lookup) return <FeedbackState state="loading" />;
    return <CourseForm key={mode + (activeCourse?.id ?? '')} lookup={lookup} listHref={listUrl.href} cancelHref={listUrl.href}
      onBack={() => setMode(undefined)} onCheckKey={checkExternalKey} onPreview={onPreview}
      initial={activeCourse && { ...activeCourse, assignments: Object.fromEntries(activeCourse.assignees.map(group => [group.areaId, group.userIds])) }}
      onSave={async ({ externalKey, ...fields }) => {
        try {
          if (activeCourse) {
            const update = await request<{ course: Course; recalculatedCount: number; preservedCompletedCount: number }>(
              '/admin/courses/' + encodeURIComponent(activeCourse.id),
              { method: 'PATCH', body: { ...fields, version: activeCourse.version } });
            setNotice('과정 수정 완료 · 마감 재계산 ' + update.recalculatedCount + '건 · 완료 유지 ' + update.preservedCompletedCount + '건');
            reloadDetail(value => value + 1);
            setMode(undefined);
            reload(value => value + 1);
            return { status: 200, ...update };
          }
          const created = await request<{ course: Course; generatedTaskCount: number }>('/admin/courses', {
            method: 'POST', body: { ...fields, externalKey, businessId },
          });
          setNotice('과정 등록 완료 · 자동 생성 ' + created.generatedTaskCount + '건');
          setSelected(created.course.id);
          setMode(undefined);
          reload(value => value + 1);
          return { status: 201, ...created };
        } catch (cause) {
          return { status: 500, code: 'INTERNAL_ERROR', message: cause instanceof Error ? cause.message : '과정을 저장하지 못했습니다.' };
        }
      }} />;
  }

  const day = kstDate(new Date());
  const unassigned = result?.items.filter(row => !row.assignees.some(group => group.userIds.length)).length;
  return <div className="mx-auto grid max-w-[1624px] gap-5">
    <header className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="m-0 text-[28px] leading-10 font-bold">과정·담당자 배정 목록</h1><p className="mt-1 text-xs text-(--ds-secondary)">과정 정보와 영역별 담당자 배정을 한곳에서 관리합니다.</p></div>
      <div className="flex flex-wrap gap-2">
        <Button onClick={onImport} disabled={!onImport} title={onImport ? undefined : "개발 MSW를 켜면 CSV 가져오기를 검증할 수 있습니다."}>CSV로 가져오기</Button>
        <Button type="primary" onClick={() => { setSelected(undefined); setDetail(undefined); setMode('create'); }}>＋ 과정 등록</Button>
      </div>
    </header>
    <section className="grid grid-cols-2 gap-4 lg:grid-cols-4" aria-label="과정 현황">
      {[
        { title: '전체 과정', value: counts?.ALL, note: '현재 사업', color: '' },
        { title: '운영 중', value: counts?.ONGOING, note: '교육 진행', color: 'text-(--ds-danger)' },
        { title: '개강 예정', value: counts?.UPCOMING, note: '시작일 기준', color: 'text-(--ds-brand)' },
        { title: '담당자 미배정', value: unassigned, note: '현재 페이지', color: '' },
      ].map(item => <Card key={item.title} className={reportCard}>
        <p className="m-0 text-xs text-(--ds-secondary)">{item.title}</p>
        <div className="mt-2 flex flex-wrap items-baseline justify-between gap-1"><strong className={'text-[28px] ' + item.color}>{item.value ?? '—'}</strong><span className="text-xs text-(--ds-secondary)">{item.note}</span></div>
      </Card>)}
    </section>
    {notice && <Alert showIcon type="success" title={notice} />}
    <Card title="등록 과정" className={reportCard}>
      <Tabs activeKey={status} onChange={value => { setStatus(value); setPage(1); }}
        items={statuses.map(item => ({ key: item.key, label: item.label + (counts ? ' ' + counts[item.key] : '') }))} />
      <Input.Search aria-label="과정 검색" placeholder="과정명 또는 외부 키 검색" allowClear className="mb-4"
        onSearch={value => { setQuery(value.trim()); setPage(1); }} />
      {error ? <FeedbackState state="error" onRetry={() => reload(value => value + 1)} /> :
        <Table className={reportTable} size="small" rowKey="id" loading={!result} dataSource={result?.items} scroll={{ x: 730 }} pagination={{ current: page, pageSize, total: result?.totalElements, showSizeChanger: false, onChange: setPage }}
          columns={[
            { title: '과정명', render: (_, row) => <strong>{row.name}</strong> },
            { title: '운영 기간', render: (_, row) => row.startDate + ' ~ ' + row.endDate },
            { title: '외부 키', dataIndex: 'externalKey' },
            { title: '배정 담당자', render: (_, row) => new Set(row.assignees.flatMap(group => group.userIds)).size + '명' },
            { title: '상태', render: (_, row) => row.startDate > day ? '개강 예정' : row.endDate < day ? '종료' : <span className="rounded bg-(--ds-primaryBg) px-2 py-1 text-(--ds-brand)">운영 중</span> },
            { title: '관리', render: (_, row) => <Button type="link" size="small" onClick={() => { setDetail(undefined); setDetailError(false); setSelected(row.id); }}>상세 보기</Button> },
          ]} />}
    </Card>
    <Modal title="과정 상세" open={Boolean(selected)} onCancel={() => setSelected(undefined)} footer={detail &&
      <Button type="primary" disabled={detail.id.startsWith("msw-csv-")} onClick={() => setMode('edit')}>과정 정보 수정</Button>}>
      {detailError ? <FeedbackState state="error" onRetry={() => reloadDetail(value => value + 1)} /> :
        detail ? <Descriptions title={detail.name} column={1} items={[
          { key: 'key', label: '외부 키', children: detail.externalKey },
          { key: 'period', label: '운영 기간', children: detail.startDate + ' ~ ' + detail.endDate },
          { key: 'capacity', label: '정원', children: detail.capacity },
          { key: 'assignment', label: '담당자 배정', children: new Set(detail.assignees.flatMap(group => group.userIds)).size + '명' },
        ]} /> : <FeedbackState state="loading" />}
    </Modal>
  </div>;
}
