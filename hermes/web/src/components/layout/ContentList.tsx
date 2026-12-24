import { useMemo, useState } from 'react';
import { ActionIcon, Badge, Box, Group, Text, Tooltip } from '@mantine/core';
import { IconPencil, IconRestore, IconTrash } from '@tabler/icons-react';
import type { ContentItem } from '../../api/types';

export type FileMark = { state: 'unsaved' | 'draft' | 'invalid'; author?: string; isNew: boolean };
const MARK_LABELS = { unsaved: 'edited', draft: 'draft', invalid: 'problem' };
const MARK_COLORS = { unsaved: 'yellow', draft: 'orange', invalid: 'red' };

const ROW_HEIGHT = 46;

/** The folder, or for entries that share one file the file name. A path that only repeats the ID is not shown. */
function locationHint(path: string) {
  if (path.includes('#')) return path.slice(0, path.indexOf('#'));
  return path.split('/').slice(0, -1).join(' / ');
}
const OVERSCAN = 8;

export function ContentList({ items, selectedPath, canManageFiles, marks = new Map(), loading = false, onOpen, onRevert, onMove, onDelete }: {
  items: ContentItem[];
  selectedPath: string;
  canManageFiles: boolean;
  marks?: Map<string, FileMark>;
  loading?: boolean;
  onOpen: (item: ContentItem) => void;
  onRevert: (item: ContentItem) => void;
  onMove: (item: ContentItem) => void;
  onDelete: (item: ContentItem) => void;
}) {
  const [scrollTop, setScrollTop] = useState(0);
  const [height, setHeight] = useState(0);
  const visible = useMemo(() => {
    const start = Math.max(0, Math.floor(scrollTop / ROW_HEIGHT) - OVERSCAN);
    const count = Math.ceil(height / ROW_HEIGHT) + OVERSCAN * 2;
    const end = Math.min(items.length, start + count);
    return { start, end, rows: items.slice(start, end) };
  }, [height, items, scrollTop]);

  return (
    <Box
      className="contentListViewport"
      onScroll={(event) => setScrollTop(event.currentTarget.scrollTop)}
      ref={(node) => {
        if (node && node.clientHeight !== height) setHeight(node.clientHeight);
      }}
    >
      <div className="contentListSpacer" style={{ height: items.length * ROW_HEIGHT }}>
        {visible.rows.map((item, index) => {
          const active = item.path === selectedPath;
          const mark = marks.get(item.path);
          const hint = [mark?.state === 'draft' && mark.author ? `Draft by ${mark.author}` : '', locationHint(item.path)].filter(Boolean).join(' · ');
          return (
            <div
              key={item.path}
              className={`contentListRow ${active ? 'active' : ''}`}
              style={{ transform: `translateY(${(visible.start + index) * ROW_HEIGHT}px)` }}
            >
              <button type="button" className="contentListText" title={item.path} aria-current={active || undefined} onClick={() => onOpen(item)}>
                <Group gap={6} wrap="nowrap">
                  <Text size="sm" fw={500} truncate>{item.id}</Text>
                  {mark && <Badge size="xs" color={MARK_COLORS[mark.state]} style={{ flexShrink: 0 }}>{mark.isNew ? 'new' : MARK_LABELS[mark.state]}</Badge>}
                </Group>
                {hint && <Text size="xs" c="dimmed" truncate>{hint}</Text>}
              </button>
              {(mark || canManageFiles) && (
                <div className="contentListActions">
                  {mark && (
                    <Tooltip label="Discard changes">
                      <ActionIcon size="sm" variant="subtle" color="yellow" aria-label={`Discard changes of ${item.id}`} onClick={() => onRevert(item)}>
                        <IconRestore size={14} />
                      </ActionIcon>
                    </Tooltip>
                  )}
                  {canManageFiles && !item.isNew && (
                    <>
                      <Tooltip label="Rename or move">
                        <ActionIcon size="sm" variant="subtle" aria-label={`Rename or move ${item.id}`} onClick={() => onMove(item)}>
                          <IconPencil size={14} />
                        </ActionIcon>
                      </Tooltip>
                      <Tooltip label="Delete file">
                        <ActionIcon size="sm" variant="subtle" className="danger" aria-label={`Delete ${item.id}`} onClick={() => onDelete(item)}>
                          <IconTrash size={14} />
                        </ActionIcon>
                      </Tooltip>
                    </>
                  )}
                </div>
              )}
            </div>
          );
        })}
      </div>
      {items.length === 0 && (
        <Text size="sm" c="dimmed" px={14} py="sm">{loading ? 'Loading files…' : 'No content found.'}</Text>
      )}
    </Box>
  );
}
