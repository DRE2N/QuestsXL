import { useCallback, useEffect, useRef, useState } from 'react';
import { CloseButton, Paper, Text } from '@mantine/core';

export type Toast = { id: number; message: string; tone: 'success' | 'error' };

/** Short confirmations. Errors stay until they are closed. */
export function useToasts() {
  const [toasts, setToasts] = useState<Toast[]>([]);
  const next = useRef(0);
  const timers = useRef<number[]>([]);
  useEffect(() => () => timers.current.forEach(window.clearTimeout), []);
  const close = useCallback((id: number) => setToasts((current) => current.filter((toast) => toast.id !== id)), []);
  const show = useCallback((message: string, tone: Toast['tone'] = 'success') => {
    const id = ++next.current;
    setToasts((current) => [...current.slice(-3), { id, message, tone }]);
    if (tone === 'success') timers.current.push(window.setTimeout(() => close(id), 4000));
  }, [close]);
  return { toasts, show, close };
}

export function Toasts({ toasts, onClose }: { toasts: Toast[]; onClose: (id: number) => void }) {
  return (
    <div className="toasts" role="status" aria-live="polite">
      {toasts.map((toast) => (
        <Paper key={toast.id} withBorder p="xs" pl="md" className={`toast ${toast.tone}`}>
          <Text size="sm">{toast.message}</Text>
          <CloseButton size="sm" aria-label="Close message" onClick={() => onClose(toast.id)} />
        </Paper>
      ))}
    </div>
  );
}
