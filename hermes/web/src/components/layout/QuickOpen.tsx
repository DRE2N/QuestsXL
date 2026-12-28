import { useEffect, useMemo, useState } from 'react';
import { Modal, TextInput } from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { ContentType } from '../../api/types';
import { typeOptions } from '../../catalog/normalizeCatalog';
import { displayNameOf, recentFiles, searchIndex, type IndexEntry } from '../../model/contentIndex';

type Hit = { key: string; title: string; hint: string; open: () => void };

/** Search across all files, content types and pages. */
export function QuickOpen({ opened, onClose, index, types, pages, onIndex, onOpenFile, onOpenType }: {
  opened: boolean; onClose: () => void; index: IndexEntry[]; types: ContentType[]; pages: Array<{ label: string; hint?: string; open: () => void }>;
  onIndex: (index: IndexEntry[]) => void; onOpenFile: (type: string, path: string) => void; onOpenType: (type: string) => void;
}) {
  const [query, setQuery] = useState('');
  const [chosen, setChosen] = useState(0);
  useEffect(() => {
    if (!opened) return;
    setQuery('');
    setChosen(0);
    void api<IndexEntry[]>('/api/content/index').then(onIndex).catch(() => undefined);
  }, [opened]);
  const labels = useMemo(() => new Map(typeOptions(types).flatMap(({ items }) => items.map(({ value, label }) => [value, label] as const))), [types]);
  const hits = useMemo<Hit[]>(() => {
    if (!opened) return [];
    const file = (entry: IndexEntry): Hit => ({ key: `${entry.type}/${entry.path}`, title: displayNameOf(entry), hint: `${labels.get(entry.type) ?? entry.type} · ${entry.id}`, open: () => onOpenFile(entry.type, entry.path) });
    const text = query.trim().toLowerCase();
    if (!text) {
      const known = new Map(index.map((entry) => [`${entry.type}/${entry.path}`, entry]));
      return recentFiles().map((entry) => file(known.get(`${entry.type}/${entry.path}`) ?? entry));
    }
    return [
      ...pages.filter(({ label }) => label.toLowerCase().includes(text)).slice(0, 8).map(({ label, hint = 'Page', open }, position) => ({ key: `page/${position}/${label}`, title: label, hint, open })),
      ...[...labels].filter(([, label]) => label.toLowerCase().includes(text)).slice(0, 4).map(([type, label]) => ({ key: `type/${type}`, title: label, hint: 'All files of this kind', open: () => onOpenType(type) })),
      ...searchIndex(index, query).map(file)
    ];
  }, [opened, query, index, labels]);
  const current = Math.min(chosen, Math.max(hits.length - 1, 0));
  const run = (hit?: Hit) => {
    if (!hit) return;
    onClose();
    hit.open();
  };
  return (
    <Modal opened={opened} onClose={onClose} withCloseButton={false} padding={0} size={620} yOffset="12vh" transitionProps={{ duration: 80 }}>
      <TextInput className="quickOpenInput" size="lg" variant="unstyled" px="md" data-autofocus aria-label="Search everything" placeholder="Search all content" leftSection={<IconSearch size={18} />} value={query}
        role="combobox" aria-expanded aria-controls="quick-open-hits" aria-activedescendant={hits[current] ? `quick-open-${current}` : undefined}
        onChange={(event) => { setQuery(event.currentTarget.value); setChosen(0); }}
        onKeyDown={(event) => {
          if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            event.preventDefault();
            const next = (current + (event.key === 'ArrowDown' ? 1 : -1) + hits.length) % Math.max(hits.length, 1);
            setChosen(next);
            document.getElementById(`quick-open-${next}`)?.scrollIntoView({ block: 'nearest' });
          }
          if (event.key === 'Enter') run(hits[current]);
        }} />
      <div id="quick-open-hits" className="quickOpenHits" role="listbox" aria-label="Results">
        {!query.trim() && hits.length > 0 && <p>Recently opened</p>}
        {hits.map((hit, position) => (
          <button key={hit.key} id={`quick-open-${position}`} type="button" role="option" aria-selected={position === current} tabIndex={-1} onMouseMove={() => setChosen(position)} onClick={() => run(hit)}>
            <span>{hit.title}</span><small>{hit.hint}</small>
          </button>
        ))}
        {hits.length === 0 && <p>{query.trim() ? 'Nothing found.' : 'Search by name or ID.'}</p>}
      </div>
    </Modal>
  );
}
