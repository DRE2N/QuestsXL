import { useMemo, useState } from 'react';
import { ActionIcon, Badge, Box, Group, Text, Tooltip } from '@mantine/core';
import { IconPencil, IconRestore, IconTrash } from '@tabler/icons-react';
import type { ContentItem } from '../../api/types';

const ROW_HEIGHT = 46;

/** The folder, or for entries that share one file the file name. A path that only repeats the ID is not shown. */
function locationHint(path: string) {
  if (path.includes('#')) return path.slice(0, path.indexOf('#'));
  return path.split('/').slice(0, -1).join(' / ');
}
const OVERSCAN = 8;

export function ContentList({ items, selectedPath, canManageFiles, dirtyPaths = new Set(), loading = false, onOpen, onRevert, onMove, onDelete }: {
  items: ContentItem[];
  selectedPath: string;
  canManageFiles: boolean;
  dirtyPaths?: Set<string>;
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
          const dirty = dirtyPaths.has(item.path);
          const hint = locationHint(item.path);
          return (
            <div
              key={item.path}
              className={`contentListRow ${active ? 'active' : ''}`}
              style={{ transform: `translateY(${(visible.start + index) * ROW_HEIGHT}px)` }}
            >
              <button type="button" className="contentListText" title={item.path} aria-current={active || undefined} onClick={() => onOpen(item)}>
                <Group gap={6} wrap="nowrap">
                  <Text size="sm" fw={500} truncate>{item.id}</Text>
                  {dirty && <Badge size="xs" color="yellow" style={{ flexShrink: 0 }}>edited</Badge>}
                </Group>
                {hint && <Text size="xs" c="dimmed" truncate>{hint}</Text>}
              </button>
              {(dirty || canManageFiles) && (
                <div className="contentListActions">
                  {dirty && (
                    <Tooltip label="Revert local edits">
                      <ActionIcon size="sm" variant="subtle" color="yellow" aria-label={`Revert ${item.id}`} onClick={() => onRevert(item)}>
                        <IconRestore size={14} />
                      </ActionIcon>
                    </Tooltip>
                  )}
                  {canManageFiles && (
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
