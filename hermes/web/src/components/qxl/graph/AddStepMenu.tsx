import { useRef, useState, type ReactNode } from 'react';
import { Popover, ScrollArea, Text, TextInput } from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import { addEntryToTarget, catalogFor, type AddTarget } from '../../../model/qxlDocument';
import { componentChoices } from '../../../model/labels';
import { useGraph } from './GraphContext';
import { StepIcon } from './stepIcons';

/** A button that offers the steps for one list, the ones used most first. */
export function AddStepMenu({ target, children, className = 'addStep', label }: { target: AddTarget; children: ReactNode; className?: string; label: string }) {
  const { catalog, docType, disabled, templates, onMutate } = useGraph();
  const [opened, setOpened] = useState(false);
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const list = useRef<HTMLDivElement>(null);
  if (disabled) return null;
  const words = query.toLowerCase().split(/\s+/).filter(Boolean);
  const choices = !opened ? [] : componentChoices(catalogFor(catalog, target.category), target.category, docType)
    .filter((choice) => templates || choice.id !== 'use_template')
    .filter((choice) => words.every((word) => `${choice.label} ${choice.id} ${choice.description ?? ''}`.toLowerCase().includes(word)))
    .sort((left, right) => words.length ? Number(matchesName(right, words)) - Number(matchesName(left, words)) : 0);
  const close = () => { setOpened(false); setQuery(''); setActive(0); };
  const add = (type: string) => {
    close();
    onMutate((draft) => addEntryToTarget(draft, target, type, catalog) ?? undefined);
  };
  const move = (offset: number) => {
    const next = Math.min(Math.max(active + offset, 0), choices.length - 1);
    setActive(next);
    list.current?.querySelectorAll('[data-choice]')[next]?.scrollIntoView({ block: 'nearest' });
  };
  return (
    <Popover opened={opened} onChange={(open) => { if (!open) close(); }} position="bottom-start" width={360} shadow="xl" trapFocus withinPortal>
      <Popover.Target>
        <button type="button" className={className} aria-label={label} title={label} onClick={(event) => { event.stopPropagation(); setOpened((open) => !open); }}>{children}</button>
      </Popover.Target>
      <Popover.Dropdown p={6} onClick={(event) => event.stopPropagation()}>
        <TextInput data-autofocus size="sm" leftSection={<IconSearch size={15} />} placeholder={label} aria-label={label} value={query}
          onChange={(event) => { setQuery(event.currentTarget.value); setActive(0); }}
          onKeyDown={(event) => {
            if (event.key === 'ArrowDown') { event.preventDefault(); move(1); }
            else if (event.key === 'ArrowUp') { event.preventDefault(); move(-1); }
            else if (event.key === 'Enter' && choices[active]) { event.preventDefault(); add(choices[active].id); }
          }} />
        <ScrollArea.Autosize mah={340} mt={6} viewportRef={list}>
          {choices.map((choice, index) => (
            <div key={choice.id}>
              {!query && index > 0 && choices[index - 1].common && !choice.common && <Text className="addStepDivider">Everything else</Text>}
              <button type="button" data-choice className={`addStepChoice ${target.category} ${index === active ? 'active' : ''}`} onMouseEnter={() => setActive(index)} onClick={() => add(choice.id)}>
                <StepIcon category={target.category} type={choice.id} />
                <span><b>{choice.label}</b><small>{choice.description || choice.id}</small></span>
              </button>
            </div>
          ))}
          {choices.length === 0 && <Text size="sm" c="dimmed" p="xs">Nothing found.</Text>}
        </ScrollArea.Autosize>
      </Popover.Dropdown>
    </Popover>
  );
}

function matchesName(choice: { id: string; label: string }, words: string[]) {
  return words.every((word) => `${choice.label} ${choice.id}`.toLowerCase().includes(word));
}
