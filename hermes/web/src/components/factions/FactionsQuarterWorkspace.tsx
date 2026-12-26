import { useMemo } from 'react';
import { Alert, Badge, Box, Group, NumberInput, Paper, ScrollArea, Select, SimpleGrid, Stack, Switch, Tabs, Text, Title, TextInput } from '@mantine/core';
import { parseDocument } from 'yaml';
import { RawYamlEditor } from '../fields/RawYamlEditor';

type Data = Record<string, any>;

/**
 * Editor for plugins/Factions/war/quarter.yml: the capital plot the emperor's alliance may build in.
 * Mirrors WinnersQuarter.Settings.validate.
 */
export function FactionsQuarterWorkspace({ selectedPath, yaml, disabled, onYamlChange }: { selectedPath: string; yaml: string; disabled: boolean; onYamlChange: (yaml: string) => void }) {
  const parsed = useMemo(() => parseYaml(yaml), [yaml]);
  const data = parsed.data;
  const hints = validate(data);

  const setIn = (path: Array<string>, value: unknown) => {
    const doc = parseDocument(yaml || '{}');
    doc.setIn(path, doc.createNode(value));
    onYamlChange(doc.toString());
  };
  const size = plotSize(data);

  const position = (key: 'pos1' | 'pos2', label: string) => (
    <Stack gap={4}>
      <Text size="sm" fw={600}>{label}</Text>
      <SimpleGrid cols={3}>
        {(['x', 'y', 'z'] as const).map((axis) => (
          <NumberInput key={axis} label={axis.toUpperCase()} value={Number(data[key]?.[axis] ?? 0)} disabled={disabled} allowDecimal={false}
            onChange={(value) => setIn([key, axis], Math.floor(Number(value || 0)))} />
        ))}
      </SimpleGrid>
    </Stack>
  );

  return (
    <ScrollArea h="calc(100dvh - var(--app-shell-header-height, 54px))">
      <Box p="lg">
        <Group justify="space-between" mb="md">
          <Box>
            <Title order={2}>{selectedPath || 'quarter.yml'}</Title>
            <Text c="dimmed" size="sm">The season winner's quarter in the capital</Text>
          </Box>
          <Group gap="xs">
            <Badge variant="outline">Factions</Badge>
            <Badge color={hints.length === 0 ? 'green' : 'red'} variant="light">{hints.length === 0 ? 'valid' : `${hints.length} problems`}</Badge>
          </Group>
        </Group>
        {parsed.error && <Paper p="md" withBorder><Text c="red" fw={700}>YAML could not be parsed.</Text><Text size="sm">{parsed.error}</Text></Paper>}
        {!parsed.error && (
          <Tabs defaultValue="editor" className="centerTabs">
            <Tabs.List>
              <Tabs.Tab value="editor">Editor</Tabs.Tab>
              <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
            </Tabs.List>
            <Tabs.Panel value="editor" pt="md">
              <Stack gap="md">
                {hints.length > 0 && <Alert color="red" variant="light" title="Problems">{hints.map((hint) => <Text key={hint} size="sm">{hint}</Text>)}</Alert>}
                <Paper p="md" withBorder className="slotBox">
                  <Stack gap="sm">
                    <Text size="sm" c="dimmed">The alliance that holds the imperial title may build inside this box; nobody else can change blocks there. When another alliance wins a season, the old build is saved to plugins/Factions/quarter/archive/ and the plot is reset from the base schematic. If the same alliance wins again, its build stays.</Text>
                    <Switch label="Quarter enabled" checked={data.enabled === true} disabled={disabled} onChange={(event) => setIn(['enabled'], event.currentTarget.checked)} />
                    <SimpleGrid cols={{ base: 1, md: 3 }}>
                      <TextInput label="World" value={String(data.world ?? '')} disabled={disabled} onChange={(event) => setIn(['world'], event.currentTarget.value)} />
                      <Select label="Who may build" data={[{ value: 'MEMBERS', label: 'All members of the alliance' }, { value: 'LEADERS', label: 'Town leaders and officers' }]}
                        value={String(data.builders ?? 'MEMBERS').toUpperCase()} disabled={disabled} onChange={(value) => value && setIn(['builders'], value)} />
                      <TextInput label="Base schematic" description="File in plugins/Factions/quarter/, origin at the lowest corner. Empty keeps the old build."
                        value={String(data.baseSchematic ?? '')} disabled={disabled} onChange={(event) => setIn(['baseSchematic'], event.currentTarget.value)} />
                    </SimpleGrid>
                    <SimpleGrid cols={{ base: 1, md: 2 }}>
                      {position('pos1', 'Corner 1')}
                      {position('pos2', 'Corner 2')}
                    </SimpleGrid>
                    {size && <Text size="sm" c="dimmed">Plot: {size.x} × {size.y} × {size.z} blocks ({(size.x * size.y * size.z).toLocaleString()} blocks)</Text>}
                  </Stack>
                </Paper>
              </Stack>
            </Tabs.Panel>
            <Tabs.Panel value="yaml" pt="md">
              <RawYamlEditor value={yaml} disabled={disabled} onChange={onYamlChange} />
            </Tabs.Panel>
          </Tabs>
        )}
      </Box>
    </ScrollArea>
  );
}

function plotSize(data: Data): { x: number; y: number; z: number } | null {
  const a = data.pos1;
  const b = data.pos2;
  if (!a || !b || typeof a !== 'object' || typeof b !== 'object') return null;
  const axes = ['x', 'y', 'z'] as const;
  if (!axes.every((axis) => Number.isInteger(a[axis]) && Number.isInteger(b[axis]))) return null;
  return { x: Math.abs(b.x - a.x) + 1, y: Math.abs(b.y - a.y) + 1, z: Math.abs(b.z - a.z) + 1 };
}

function validate(data: Data): string[] {
  const problems: string[] = [];
  if (!String(data.world ?? '').trim()) problems.push('world is missing.');
  for (const key of ['pos1', 'pos2']) {
    const pos = data[key];
    if (!pos || typeof pos !== 'object') {
      problems.push(`${key} is missing (x, y, z).`);
      continue;
    }
    for (const axis of ['x', 'y', 'z']) {
      if (!Number.isInteger(pos[axis])) problems.push(`${key}.${axis} must be a whole number.`);
    }
  }
  const size = plotSize(data);
  if (size && size.x * size.y * size.z > 4_000_000) {
    problems.push(`The plot is ${size.x}×${size.y}×${size.z} blocks; keep it under 4 million blocks so archiving stays fast.`);
  }
  if (!['MEMBERS', 'LEADERS'].includes(String(data.builders ?? 'MEMBERS').toUpperCase())) problems.push('builders must be MEMBERS or LEADERS.');
  const base = String(data.baseSchematic ?? '');
  if (base.includes('/') || base.includes('\\') || base.includes('..')) problems.push('baseSchematic must be a plain file name in plugins/Factions/quarter/.');
  return problems;
}

function parseYaml(yaml: string): { data: Data; error?: string } {
  try {
    const parsed = parseDocument(yaml || '{}').toJS();
    return { data: parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {} };
  } catch (error) {
    return { data: {}, error: error instanceof Error ? error.message : 'Invalid YAML' };
  }
}
