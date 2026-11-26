import { formatTaskDate } from '../tasks/taskDates.ts';
import { isProgressStatus, taskStatusLabel } from '../tasks/taskStatus.ts';
import type { Task } from '../tasks/types.ts';
import { useState } from 'react';
import { Button, Card, Modal } from 'antd';
import { FeedbackState, StatusTag, useDesignSystem } from '../../shared/design-system/index.ts';
import { compareTaskDueDates } from '../tasks/taskDates.ts';

export function LeaderCourseProgress({
  courses,
  tasks,
}: {
  courses: { courseId: string; courseName: string; total: number; done: number; overdue: number }[];
  tasks: Task[];
}) {
  const { getContainer } = useDesignSystem();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selected = courses.find((course) => course.courseId === selectedId);
  const rows = selected
    ? tasks.filter((task) => task.course === selected.courseName).sort((a, b) => compareTaskDueDates(a, b, true))
    : [];
  const close = () => setSelectedId(null);

  return (
    <Card className="leader-course-progress mt-5" title="과정별 진행 · 기한 위험">
      {courses.length ? (
        <div className="leader-course-table-wrap overflow-x-auto rounded-lg border border-solid border-(--ds-border) [&_table]:w-full [&_table]:border-collapse [&_table]:text-left [&_th]:px-3.5 [&_th]:py-3 [&_td]:px-3.5 [&_td]:py-3 [&_thead]:bg-(--ds-subtle) [&_thead]:text-(--ds-secondary) [&_tbody_tr]:border-0 [&_tbody_tr]:border-t [&_tbody_tr]:border-solid [&_tbody_tr]:border-(--ds-border) [&_td]:whitespace-nowrap [&_td[data-overdue=true]]:font-semibold [&_td[data-overdue=true]]:text-(--ds-danger)">
          <table aria-label="과정별 진행 및 기한 위험">
            <thead>
              <tr>
                <th scope="col">과정</th>
                <th scope="col">완료 / 전체</th>
                <th scope="col">기한 지남</th>
                <th scope="col">확인</th>
              </tr>
            </thead>
            <tbody>
              {courses.map((course) => (
                <tr key={course.courseId}>
                  <th scope="row">{course.courseName}</th>
                  <td>
                    {course.done} / {course.total}
                  </td>
                  <td data-overdue={course.overdue > 0}>{course.overdue}건</td>
                  <td>
                    <Button
                      type="link"
                      onClick={() => setSelectedId(course.courseId)}
                      aria-label={`${course.courseName} 상세 보기`}
                    >
                      상세 ›
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <FeedbackState state="empty" title="표시할 과정이 없습니다." />
      )}
      <Modal
        open={Boolean(selected)}
        title={selected?.courseName}
        onCancel={close}
        width={640}
        centered
        getContainer={getContainer}
        footer={<Button onClick={close}>닫기</Button>}
      >
        {selected && (
          <>
            <p className="ds-muted">
              완료 {selected.done} / {selected.total}건 · 기한 지남 {selected.overdue}건
            </p>
            {rows.length ? (
              <div className="leader-course-table-wrap overflow-x-auto rounded-lg border border-solid border-(--ds-border) [&_table]:w-full [&_table]:border-collapse [&_table]:text-left [&_th]:px-3.5 [&_th]:py-3 [&_td]:px-3.5 [&_td]:py-3 [&_thead]:bg-(--ds-subtle) [&_thead]:text-(--ds-secondary) [&_tbody_tr]:border-0 [&_tbody_tr]:border-t [&_tbody_tr]:border-solid [&_tbody_tr]:border-(--ds-border) [&_td]:whitespace-nowrap [&_td[data-overdue=true]]:font-semibold [&_td[data-overdue=true]]:text-(--ds-danger)">
                <table aria-label={`${selected.courseName} 업무 목록`}>
                  <thead>
                    <tr>
                      <th scope="col">업무</th>
                      <th scope="col">마감일</th>
                      <th scope="col">상태</th>
                    </tr>
                  </thead>
                  <tbody>
                    {rows.map((task) => (
                      <tr key={task.id}>
                        <th scope="row">{task.title}</th>
                        <td>
                          {task.dueDate ? (
                            <time dateTime={task.dueDate}>{formatTaskDate(task.dueDate)}</time>
                          ) : (
                            '마감 없음'
                          )}
                        </td>
                        <td>
                          <StatusTag lightProgress={isProgressStatus(task.status)} tone={task.tone}>
                            {taskStatusLabel(task.status)}
                          </StatusTag>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <FeedbackState state="empty" title="표시할 업무가 없습니다." />
            )}
          </>
        )}
      </Modal>
    </Card>
  );
}
