import { useEffect, useState } from 'react';
import { Button, Modal, Table } from 'antd';
import { FeedbackState } from '../../shared/design-system/index.ts';
import type { CourseFields } from './courseWrite.ts';
import type { SchedulePreview, ScheduleRow } from './courseSchedulePreview.ts';
import backIcon from './course-confirm-back.svg';
import infoIcon from './course-confirm-info.svg';

function dateLabel(date: string) {
  return new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium', timeZone: 'UTC' }).format(
    new Date(date + 'T00:00:00Z'),
  );
}

export function CourseCreationConfirmation({
  fields,
  saving,
  onPreview,
  onCancel,
  onConfirm,
  userLabels,
}: {
  fields: CourseFields;
  saving: boolean;
  onPreview?: (fields: CourseFields, signal: AbortSignal) => Promise<SchedulePreview>;
  onCancel: () => void;
  onConfirm: () => void;
  userLabels: Map<string, string>;
}) {
  const [result, setResult] = useState<SchedulePreview>();
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    if (!onPreview) return;
    const controller = new AbortController();
    void onPreview(fields, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setResult(data);
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailed(true);
      });
    return () => controller.abort();
  }, [fields, onPreview]);

  return (
    <Modal
      open
      centered
      width={882}
      footer={null}
      closable={false}
      keyboard={!saving}
      mask={{ closable: !saving }}
      onCancel={onCancel}
      styles={{ body: { maxHeight: '80dvh', overflowY: 'auto' } }}
      title={
        <div className="grid gap-4">
          <div>
            <button
              type="button"
              className="border-0 bg-transparent p-0 [[data-theme=dark]_&]:invert"
              aria-label="생성 확인 닫기"
              disabled={saving}
              onClick={onCancel}
            >
              <img src={backIcon} alt="" />
            </button>
          </div>
          <h2 className="m-0 text-[22px] leading-8 font-bold">과정을 생성하시겠습니까?</h2>
        </div>
      }
    >
      <div className="grid gap-5 pt-4">
        <section className="grid gap-2 rounded-md bg-(--ds-brandTintOnSurface) p-4 text-[13px]">
          <strong>개설 과정</strong>
          <p className="m-0">
            <strong className="mr-2">과정명</strong>
            {fields.name}
          </p>
          <p className="m-0 flex flex-wrap gap-x-2">
            <strong>시작일</strong>
            {dateLabel(fields.startDate)} <span>~</span> <strong>종료일</strong>
            {dateLabel(fields.endDate)}
          </p>
        </section>
        {onPreview && !result && !failed ? (
          <FeedbackState state="loading" title="업무 일정을 계산하고 있습니다." />
        ) : (
          <div className="flex items-center gap-2 text-[13px]">
            <img src={infoIcon} alt="" />
            <span>
              {result
                ? '예상 할 일 ' +
                  result.total +
                  '건 중 ' +
                  result.changes.length +
                  '건의 마감이 직전 영업일로 조정됩니다.'
                : '일정 변경 사항은 과정을 생성한 뒤 확인할 수 있습니다.'}
            </span>
          </div>
        )}
        <section className="min-w-0">
          <h3 className="mb-3 text-lg font-bold">업무 일정 변경 사항</h3>
          <Table<ScheduleRow>
            aria-label="업무 일정 변경 사항"
            size="middle"
            rowKey="id"
            dataSource={result?.changes ?? []}
            scroll={{ x: 670 }}
            className="[&_.ant-table-thead_th]:bg-(--ds-brandTintOnSurface)! [&_.ant-table-thead_th]:text-(--ds-secondary)! [&_.ant-table-tbody_td]:text-[13px]"
            pagination={result && result.changes.length > 5 ? { pageSize: 5, showSizeChanger: false } : false}
            locale={{ emptyText: result ? '조정될 마감일이 없습니다.' : '표시할 일정 변경 사항이 없습니다.' }}
            columns={[
              {
                title: '할 일 / 기준',
                render: (_, row) => (
                  <>
                    <strong>{row.title}</strong>
                    <span className="block text-xs text-(--ds-secondary)">{row.basis}</span>
                  </>
                ),
              },
              { title: '원계산일', render: (_, row) => dateLabel(row.rawDate) },
              {
                title: '최종 기한',
                render: (_, row) => <strong className="text-(--ds-danger)">{dateLabel(row.dueDate)}</strong>,
              },
              { title: '당김 사유', dataIndex: 'reason' },
              {
                title: '담당자',
                render: (_, row) =>
                  fields.assignees
                    .find((group) => group.areaId === row.areaId)
                    ?.userIds.map((id) => userLabels.get(id) ?? id)
                    .join(' · ') || '미배정',
              },
            ]}
          />
        </section>
        <div className="flex justify-end gap-3">
          <Button disabled={saving} onClick={onCancel}>
            아니오
          </Button>
          <Button
            className="min-w-28"
            type="primary"
            loading={saving}
            disabled={Boolean(onPreview && !result && !failed)}
            onClick={onConfirm}
          >
            생성하기
          </Button>
        </div>
      </div>
    </Modal>
  );
}
