import { useState } from 'react';
import { Badge, Box, Button, Code, Collapse, Group, Paper, Stack, Text } from '@mantine/core';

export type CheckMessage = {
  title?: string;
  message: string;
  source?: string;
  relatedTo?: string;
  path?: string;
  location?: string;
  hint?: string;
  severity?: 'error' | 'warning' | 'info';
  code?: string;
  line?: number;
  column?: number;
  componentType?: string;
  referenceTarget?: string;
  stacktrace?: string;
  stackPreview?: string;
};

export function CheckMessageCard({ message, onNavigate }: { message: CheckMessage; onNavigate?: () => void }) {
  const [open, setOpen] = useState(false);
  const stacktrace = (message.stacktrace || message.stackPreview || '').trim();
  const passed = /passed|completed/i.test(message.title || '');
  const severity = passed ? 'info' : (message.severity || 'error');
  const color = passed ? 'green' : severity === 'warning' ? 'yellow' : severity === 'info' ? 'blue' : 'red';
  const position = message.line ? `Line ${message.line}${message.column ? `:${message.column}` : ''}` : '';
  return (
    <Paper p="sm" withBorder style={{ borderLeft: `3px solid var(--mantine-color-${color}-6)` }}>
      <Stack gap={6}>
        <Group justify="space-between" align="start" gap="xs">
          <Box>
            <Group gap="xs">
              <Text fw={700} c={color}>{message.title || 'Check failed'}</Text>
              {!passed && <Badge size="xs" color={color} variant="light">{severity}</Badge>}
              {message.code && message.code !== message.title && <Badge size="xs" variant="outline">{message.code}</Badge>}
            </Group>
            {(message.location || position) && <Code>{[message.location, position].filter(Boolean).join(' · ')}</Code>}
          </Box>
          {stacktrace && (
            <Button size="compact-xs" variant="subtle" onClick={() => setOpen((current) => !current)}>
              {open ? 'Hide stacktrace' : 'Show stacktrace'}
            </Button>
          )}
        </Group>
        {message.message && <Text size="sm">{message.message}</Text>}
        {onNavigate && <Button variant="subtle" size="compact-xs" onClick={onNavigate}>Open location</Button>}
        {(message.componentType || message.referenceTarget) && (
          <Group gap="xs">
            {message.componentType && <Badge size="sm" variant="light">Component: {message.componentType}</Badge>}
            {message.referenceTarget && <Badge size="sm" variant="light">Reference: {message.referenceTarget}</Badge>}
          </Group>
        )}
        {message.hint && <Text size="xs" c="dimmed">Hint: {message.hint}</Text>}
        {stacktrace && (
          <Collapse in={open}>
            <Code block>{stacktrace}</Code>
          </Collapse>
        )}
      </Stack>
    </Paper>
  );
}
