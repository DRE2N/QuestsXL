import { useEffect, useMemo, useRef, useState } from 'react';
import { ActionIcon, Badge, Menu, Text } from '@mantine/core';
import { IconChevronRight, IconCopy, IconDots, IconPencil, IconRestore, IconTrash } from '@tabler/icons-react';
import type { ContentItem } from '../../api/types';
import { displayNameOf, folderOf, treeRows, type TreeRow } from '../../model/contentIndex';
import './contentList.css';

export type FileMark = { state: 'unsaved' | 'draft' | 'invalid'; author?: string; isNew: boolean };
const MARK_LABELS = { unsaved: 'edited', draft: 'draft', invalid: 'problem' };
const MARK_COLORS = { unsaved: 'yellow', draft: 'orange', invalid: 'red' };

const ROW_HEIGHT = 42;
const OVERSCAN = 8;
/** Below this number of files, all folders start open. */
const FEW_FILES = 25;
const foldersKey = (type: string) => `hermes.folders.${type}`;

function savedFolders(type: string): Record<string, boolean> {
  try {
    return JSON.parse(localStorage.getItem(foldersKey(type)) ?? '{}') ?? {};
  } catch {
    return {};
  }
}

/** The files of a type in their folders, or a plain list while searching. */
export function ContentList({ type, items, searching, selectedPath, canCreate, canManageFiles, marks = new Map(), loading = false, onOpen, onRevert, onCopy, onMove, onDelete }: {
  type: string;
  items: ContentItem[];
  searching: boolean;
  selectedPath: string;
  canCreate: boolean;
  canManageFiles: boolean;
  marks?: Map<string, FileMark>;
  loading?: boolean;
  onOpen: (item: ContentItem) => void;
  onRevert: (item: ContentItem) => void;
  onCopy: (item: ContentItem) => void;
  onMove: (item: ContentItem) => void;
  onDelete: (item: ContentItem) => void;
}) {
  const viewport = useRef<HTMLDivElement>(null);
  const [scrollTop, setScrollTop] = useState(0);
  const [height, setHeight] = useState(0);
  const [folders, setFolders] = useState(() => savedFolders(type));
  useEffect(() => setFolders(savedFolders(type)), [type]);
  useEffect(() => {
    const node = viewport.current!;
    const observer = new ResizeObserver(() => setHeight(node.clientHeight));
    observer.observe(node);
    return () => observer.disconnect();
  }, []);

  const rows = useMemo<TreeRow[]>(() => {
    if (searching) return items.map((item) => ({ kind: 'file', item, depth: 0 }));
    const few = items.length <= FEW_FILES;
    return treeRows(items, (folder) => folders[folder] ?? few);
  }, [items, searching, folders]);

  const toggle = (folder: string, open: boolean) => setFolders((current) => {
    const next = { ...current, [folder]: open };
    localStorage.setItem(foldersKey(type), JSON.stringify(next));
    return next;
  });

  // A file that was opened from somewhere else is shown in the list.
  const listed = items.some((item) => item.path === selectedPath);
  useEffect(() => {
    if (!selectedPath || !listed || searching) return;
    const parts = folderOf(selectedPath).split('/').filter(Boolean);
    const parents = parts.map((_, index) => parts.slice(0, index + 1).join('/'));
    setFolders((current) => parents.every((folder) => current[folder]) ? current : { ...current, ...Object.fromEntries(parents.map((folder) => [folder, true])) });
  }, [selectedPath, listed, type]);
  const selectedRow = rows.findIndex((row) => row.kind === 'file' && row.item.path === selectedPath);
  useEffect(() => {
    const node = viewport.current!;
    const top = selectedRow * ROW_HEIGHT;
    if (selectedRow >= 0 && node.clientHeight > 0 && (top < node.scrollTop || top + ROW_HEIGHT > node.scrollTop + node.clientHeight)) node.scrollTop = top - node.clientHeight / 3;
  }, [selectedPath, selectedRow >= 0, type, height > 0]);

  const start = Math.max(0, Math.floor(scrollTop / ROW_HEIGHT) - OVERSCAN);
  const visible = rows.slice(start, start + Math.ceil(height / ROW_HEIGHT) + OVERSCAN * 2);
  return (
    <div className="contentListViewport" ref={viewport} onScroll={(event) => setScrollTop(event.currentTarget.scrollTop)}>
      <div className="contentListSpacer" style={{ height: rows.length * ROW_HEIGHT }}>
        {visible.map((row, index) => {
          const style = { transform: `translateY(${(start + index) * ROW_HEIGHT}px)`, '--depth': row.depth } as React.CSSProperties;
          if (row.kind === 'folder') return (
            <div key={`folder:${row.path}`} className="contentListRow folder" style={style}>
              <button type="button" className="contentListText" aria-expanded={row.open} onClick={() => toggle(row.path, !row.open)}>
                <IconChevronRight size={14} /><span>{row.label}</span><small>{row.count}</small>
              </button>
            </div>
          );
          const { item } = row;
          const active = item.path === selectedPath;
          const mark = marks.get(item.path);
          const title = displayNameOf(item);
          const hint = [mark?.state === 'draft' && mark.author ? `Draft by ${mark.author}` : '', title !== item.id ? item.id : '', searching ? folderOf(item.path) : ''].filter(Boolean).join(' · ');
          return (
            <div key={item.path} className={`contentListRow ${active ? 'active' : ''}`} style={style}>
              <button type="button" className="contentListText" title={`${title}\n${item.path}`} aria-current={active || undefined} onClick={() => onOpen(item)}>
                <span className="contentListName"><span>{title}</span>{mark && <Badge size="xs" color={MARK_COLORS[mark.state]}>{mark.isNew ? 'new' : MARK_LABELS[mark.state]}</Badge>}</span>
                {hint && <small>{hint}</small>}
              </button>
              {(mark || canCreate || canManageFiles) && <Menu position="bottom-end">
                <Menu.Target><ActionIcon size="sm" variant="subtle" color="gray" className="contentListMenu" aria-label={`More for ${title}`}><IconDots size={15} /></ActionIcon></Menu.Target>
                <Menu.Dropdown>
                  {canCreate && <Menu.Item leftSection={<IconCopy size={15} />} onClick={() => onCopy(item)}>Make a copy</Menu.Item>}
                  {canManageFiles && !item.isNew && <Menu.Item leftSection={<IconPencil size={15} />} onClick={() => onMove(item)}>Rename or move</Menu.Item>}
                  {mark && <Menu.Item leftSection={<IconRestore size={15} />} onClick={() => onRevert(item)}>Discard changes</Menu.Item>}
                  {canManageFiles && !item.isNew && <Menu.Item color="red" leftSection={<IconTrash size={15} />} onClick={() => onDelete(item)}>Delete</Menu.Item>}
                </Menu.Dropdown>
              </Menu>}
            </div>
          );
        })}
      </div>
      {items.length === 0 && <Text size="sm" c="dimmed" px={14} py="sm">{loading ? 'Loading files…' : searching ? 'Nothing found.' : 'There are no files yet.'}</Text>}
    </div>
  );
}
