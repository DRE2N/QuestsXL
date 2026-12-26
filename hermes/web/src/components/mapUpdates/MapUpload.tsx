import { useRef, useState } from 'react';
import { Button, Progress, Text } from '@mantine/core';
import { IconUpload } from '@tabler/icons-react';
import { api } from '../../api/client';
import { uploadMap } from '../../model/mapUpdates';

export function MapUpload({ label = 'Upload map', onUploaded, onError }: { label?: string; onUploaded: (name: string) => Promise<void>; onError: (message: string) => void }) {
  const input = useRef<HTMLInputElement>(null);
  const [share, setShare] = useState<number>();

  const upload = async (file: File | undefined) => {
    if (!file) return;
    setShare(0);
    try {
      await uploadMap(file, setShare, (path, body) => api(path, { method: 'PUT', body, headers: { 'Content-Type': 'application/octet-stream' } }));
      await onUploaded(file.name);
    } catch (error) {
      onError(error instanceof Error ? error.message : String(error));
    } finally {
      setShare(undefined);
      if (input.current) input.current.value = '';
    }
  };

  return <>
    <input ref={input} hidden type="file" accept=".world" onChange={(event) => void upload(event.currentTarget.files?.[0])} />
    {share == null
      ? <Button variant="light" leftSection={<IconUpload size={16} />} onClick={() => input.current?.click()}>{label}</Button>
      : <div role="status"><Text size="sm" mb={6}>Uploading, {Math.floor(share * 100)} %</Text><Progress value={share * 100} aria-label="Upload" /></div>}
  </>;
}
