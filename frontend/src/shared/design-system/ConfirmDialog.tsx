import { useRef, useState } from 'react';
import { Alert, Modal } from 'antd';
import { useDesignSystem } from './DesignSystemProvider.tsx';

// Promise 완료 전 닫히지 않고 중복 실행을 막는 공통 확인 패턴.
export function ConfirmDialog({
  open,
  title,
  children,
  onConfirm,
  onCancel,
  confirmLabel = '확인',
  danger = false,
  confirmDisabled = false,
}: {
  open: boolean;
  title: React.ReactNode;
  children?: React.ReactNode;
  onConfirm: () => void | Promise<void>;
  onCancel: () => void;
  confirmLabel?: string;
  danger?: boolean;
  confirmDisabled?: boolean;
}) {
  const { getContainer } = useDesignSystem();
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const running = useRef(false);
  async function confirm() {
    if (running.current || confirmDisabled) return;
    running.current = true;
    setBusy(true);
    setFailed(false);
    try {
      await onConfirm();
    } catch {
      setFailed(true);
    } finally {
      running.current = false;
      setBusy(false);
    }
  }
  function cancel() {
    if (!running.current) {
      setFailed(false);
      onCancel();
    }
  }
  return (
    <Modal
      open={open}
      title={title}
      centered
      getContainer={getContainer}
      onOk={confirm}
      onCancel={cancel}
      okText={confirmLabel}
      cancelText="취소"
      confirmLoading={busy}
      closable={!busy}
      keyboard={!busy}
      maskClosable={!busy}
      okButtonProps={{ danger, disabled: confirmDisabled }}
      cancelButtonProps={{ disabled: busy }}
    >
      {children}
      {failed && (
        <Alert className="ds-dialog-error" title="처리하지 못했습니다. 다시 시도해 주세요." type="error" showIcon />
      )}
    </Modal>
  );
}
