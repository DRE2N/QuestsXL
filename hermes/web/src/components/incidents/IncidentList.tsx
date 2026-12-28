import { useMemo } from 'react';
import { ActionIcon, Badge, Button, Menu, Text } from '@mantine/core';
import { IconCopy, IconDots, IconTrash } from '@tabler/icons-react';
import type { CheckMessage } from '../checks/CheckMessageCard';
import { asRecord, omit } from '../../lib/values';
import { useYamlForm } from '../editor/EditorFrame';
import type { FileMark } from '../layout/ContentList';
import { patternUse } from '../../model/patterns';
import { incidentPath } from './incidentDocument';
import { incidentName, recipeProblems } from './incidents';

/** The incidents of incidents.yml in place of its file in the sidebar. */
export function IncidentList({ yaml, chosen, search, messages, mark, disabled, onChoose, onYamlChange, onDiscard }: {
  yaml: string; chosen: string; search: string; messages: CheckMessage[]; mark?: FileMark; disabled: boolean;
  onChoose: (section: string) => void; onYamlChange: (yaml: string) => void; onDiscard: () => void;
}) {
  const { data, update } = useYamlForm(yaml, onYamlChange);
  const recipes = asRecord(data.recipes);
  const entries = useMemo(() => {
    const failed = new Set(messages.filter((message) => message.severity !== 'info').map((message) => incidentPath(message.path)?.id));
    return Object.entries(recipes).map(([id, recipe]) => ({ id, name: incidentName(id, recipe), group: patternUse(recipe) ? 'pattern' : 'regional' in asRecord(recipe) ? 'regional' : 'tagged', problem: failed.has(id) || recipeProblems(id, recipe).length > 0 }));
  }, [data, messages]);
  const wanted = search.trim().toLowerCase();
  const found = entries.filter(({ id, name }) => !wanted || id.includes(wanted) || name.toLowerCase().includes(wanted));
  const copy = (id: string) => {
    let number = 2;
    while (`${id}_${number}` in recipes) number++;
    update('recipes', { ...recipes, [`${id}_${number}`]: structuredClone(recipes[id]) });
    onChoose(`${id}_${number}`);
  };
  return <>
    <nav className="incidentList" aria-label="Incidents">
      {[{ label: 'Living regions', id: 'regional' }, { label: 'From a pattern', id: 'pattern' }, { label: 'Tagged places', id: 'tagged' }].map((group) => {
        const rows = found.filter((entry) => entry.group === group.id);
        return (rows.length > 0 || (group.id === 'tagged' && !wanted)) && <section key={group.label}>
          <h3>{group.label}</h3>
          {rows.map(({ id, name, problem }) => <div key={id} className={`contentListRow ${id === chosen ? 'active' : ''}`}>
            <button type="button" className="contentListText" title={`${name}\n${id}`} aria-current={id === chosen || undefined} onClick={() => onChoose(id)}>
              <span className="contentListName"><span>{name}</span>{problem && <Badge size="xs" color="red">problem</Badge>}</span>
              <small>{id}</small>
            </button>
            {!disabled && <Menu position="bottom-end">
              <Menu.Target><ActionIcon size="sm" variant="subtle" color="gray" className="contentListMenu" aria-label={`More for ${name}`}><IconDots size={15} /></ActionIcon></Menu.Target>
              <Menu.Dropdown>
                <Menu.Item leftSection={<IconCopy size={15} />} onClick={() => copy(id)}>Make a copy</Menu.Item>
                <Menu.Item color="red" leftSection={<IconTrash size={15} />} onClick={() => update('recipes', omit(recipes, [id]))}>Remove</Menu.Item>
              </Menu.Dropdown>
            </Menu>}
          </div>)}
          {group.id === 'tagged' && !wanted && <div className={`contentListRow ${chosen === '+places' ? 'active' : ''}`}>
            <button type="button" className="contentListText" aria-current={chosen === '+places' || undefined} onClick={() => onChoose('+places')}><span className="contentListName"><span>Tags of places</span></span></button>
          </div>}
        </section>;
      })}
      {found.length === 0 && wanted && <Text size="sm" c="dimmed" px={14} py="sm">Nothing found.</Text>}
    </nav>
    {mark && <footer className="incidentListFoot">
      <span>{mark.state === 'draft' ? `Draft${mark.author ? ` by ${mark.author}` : ''}` : mark.state === 'invalid' ? 'Edited, has problems' : 'Edited'}</span>
      <Button size="compact-xs" variant="subtle" onClick={onDiscard}>Discard changes</Button>
    </footer>}
  </>;
}
