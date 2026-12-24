import { useEffect, useMemo, useState } from 'react';
import { Badge, Box, Group, Paper, ScrollArea, Tabs, Text, Title } from '@mantine/core';
import type { ContentItem, QxlDocument, Selection } from '../../api/types';
import type { CheckMessage } from '../checks/CheckMessageCard';
import { DaedalusModelsWorkspace } from '../daedalus/DaedalusModelsWorkspace';
import { EventDryRun } from '../events/EventDryRun';
import { EventRunInspector } from '../events/EventRunInspector';
import { RawYamlEditor } from '../fields/RawYamlEditor';
import { GRAPH_TYPES, structuredWorkspace, WORKSPACES, type WorkspaceProps } from '../workspaces';
import { ContentGraph } from './graph/ContentGraph';
import type { Issue, MutateDoc } from './graph/GraphContext';

export type GraphProps = {
  doc: QxlDocument;
  contentId: string;
  selection: Selection;
  issues: Map<string, Issue[]>;
  sourceJump?: { line: number; column?: number };
  onSelect: (selection: Selection) => void;
  onMutate: MutateDoc;
};

/** The editor that fits the type of the open file. */
export function VisualWorkspace({ graph, selectedItem, onRefreshItems, onOpenPath, onChecks, ...props }: WorkspaceProps & {
  graph: GraphProps;
  selectedItem?: ContentItem;
  onRefreshItems: () => Promise<ContentItem[]>;
  onOpenPath: (path: string) => void | Promise<void>;
  onChecks: (checks: CheckMessage[]) => void;
}) {
  const { selectedType, selectedPath, disabled } = props;
  if (GRAPH_TYPES.includes(selectedType)) return <GraphWorkspace {...props} {...graph} />;
  if (selectedType === 'daedalusModels') {
    return <DaedalusModelsWorkspace selectedPath={selectedPath} selectedItem={selectedItem} disabled={disabled} onRefreshItems={onRefreshItems} onOpenPath={onOpenPath} onChecks={onChecks} />;
  }
  const Workspace = WORKSPACES[selectedType] ?? structuredWorkspace;
  return <Workspace key={selectedType === 'dialogues' ? selectedPath : selectedType} {...props} />;
}

function GraphWorkspace({ doc, contentId, selection, issues, sourceJump, onSelect, onMutate, selectedType, selectedPath, yaml, catalog, assets, disabled, onYamlChange }: WorkspaceProps & GraphProps) {
  const [view, setView] = useState<string | null>('editor');
  useEffect(() => { setView('editor'); }, [selectedPath]);
  useEffect(() => { if (sourceJump) setView('yaml'); }, [sourceJump]);
  const isEvent = selectedType === 'events';
  const [folder, name] = useMemo(() => {
    const slash = selectedPath.lastIndexOf('/');
    return [selectedPath.slice(0, Math.max(slash, 0)), selectedPath.slice(slash + 1).replace(/\.ya?ml$/i, '')];
  }, [selectedPath]);
  return (
    <Box px="lg" pt="md">
      <Group gap="xs" align="baseline" mb={4}>
        <Title order={2}>{name || 'No content selected'}</Title>
        {folder && <Text c="dimmed" size="sm">{folder}</Text>}
        {disabled && <Badge color="gray" variant="light">Read only</Badge>}
      </Group>
      <Tabs value={view} onChange={setView} className="centerTabs" keepMounted={false}>
        <Tabs.List>
          <Tabs.Tab value="editor">Editor</Tabs.Tab>
          <Tabs.Tab value="yaml">Raw YAML</Tabs.Tab>
          {isEvent && <Tabs.Tab value="preview">Dry run</Tabs.Tab>}
          {isEvent && !disabled && <Tabs.Tab value="run">Live run</Tabs.Tab>}
        </Tabs.List>
        <Tabs.Panel value="editor" pt="md">
          <ScrollArea h="calc(100vh - 165px)" type="auto">
            {doc.parseError
              ? <Paper p="md" withBorder><Text c="red" fw={700}>The YAML has an error, so the graph can't be shown.</Text><Text size="sm">{doc.parseError}</Text></Paper>
              : <ContentGraph key={selectedPath} doc={doc} contentId={contentId} catalog={catalog} assets={assets} selection={selection} disabled={disabled} issues={issues} onSelect={onSelect} onMutate={onMutate} />}
          </ScrollArea>
        </Tabs.Panel>
        <Tabs.Panel value="yaml" pt="md">
          <ScrollArea h="calc(100vh - 165px)"><RawYamlEditor value={yaml} focusPosition={sourceJump} onChange={onYamlChange} minRows={32} disabled={disabled} /></ScrollArea>
        </Tabs.Panel>
        {isEvent && <Tabs.Panel value="preview" pt="md">
          <ScrollArea h="calc(100vh - 165px)"><EventDryRun path={selectedPath} yaml={yaml} /></ScrollArea>
        </Tabs.Panel>}
        {isEvent && !disabled && <Tabs.Panel value="run" pt="md">
          <ScrollArea h="calc(100vh - 165px)"><EventRunInspector key={contentId} eventId={contentId} /></ScrollArea>
        </Tabs.Panel>}
      </Tabs>
    </Box>
  );
}
