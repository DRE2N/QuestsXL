import { useState } from 'react';
import { Button, Text } from '@mantine/core';
import { parse, stringify } from 'yaml';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { missingValues, newestVersion, usesOf, type PatternUse, type Patterns } from '../../model/patterns';
import { useAnswer, useDraft } from '../authoring/draft';
import { Advanced, Card } from '../editor/EditorFrame';
import { StructuredValueField } from '../fields/StructuredValueField';
import { PatternForm } from './PatternForm';
import { UpgradeDialog } from './UpgradeDialog';
import '../authoring/authoring.css';

type Expanded = { yaml: string; error?: string | null };

/** The steps that a pattern makes out of the answers. */
export function useExpanded(id: string, recipe: unknown) {
  const { draft } = useDraft();
  return useAnswer<Expanded>('pattern-expand', recipe ? { use: stringify(recipe), patterns: draft?.patterns } : null, `expand ${id}`);
}

/** An incident that follows a pattern, as a form. */
export function PatternRecipe({ id, use, recipes, known, expanded, assets, disabled, onChange }: {
  id: string; use: PatternUse; recipes: Record<string, unknown>; known?: Patterns; expanded?: Expanded; assets: AssetCatalog; disabled: boolean; onChange: (recipes: Record<string, unknown>) => void;
}) {
  const [upgrading, setUpgrading] = useState(false);
  const pattern = known?.patterns[use.pattern], version = pattern?.versions[use.version], newest = newestVersion(pattern);
  const set = (fields: Record<string, unknown>) => onChange({ ...recipes, [id]: Object.fromEntries(Object.entries({ ...asRecord(recipes[id]), ...fields }).filter(([, value]) => value !== undefined)) });
  if (!known) return <Text c="dimmed">Loading the pattern…</Text>;
  if (!pattern || !version) return <Text c="red">{pattern ? `The pattern “${pattern.name}” has no version ${use.version}.` : `There is no pattern called “${use.pattern}”.`}</Text>;
  const outdated = usesOf(recipes, use.pattern).filter((other) => other.use.version < newest).length;
  return <>
    {use.version < newest && !disabled && <div className="patternNews">
      <span>Version {newest} of “{pattern.name}” is there<small>{pattern.versions[newest].changes}{outdated > 1 && ` · ${outdated} incidents use an older one`}</small></span>
      <Button size="xs" variant="light" onClick={() => setUpgrading(true)}>Compare</Button>
      <UpgradeDialog pattern={pattern} version={newest} recipes={recipes} opened={upgrading} onClose={() => setUpgrading(false)}
        onUpgrade={(ids) => onChange({ ...recipes, ...Object.fromEntries(ids.map((each) => [each, { ...asRecord(recipes[each]), version: newest }])) })} />
    </div>}
    <Card title={pattern.name} hint={pattern.description}>
      {missingValues(version, use.values).map(({ id: missing, label }) => <Text key={missing} size="sm" c="red">Still missing: {label}</Text>)}
      {expanded?.error && missingValues(version, use.values).length === 0 && <Text size="sm" c="red" role="alert">{expanded.error}</Text>}
      <PatternForm version={version} values={use.values} assets={assets} disabled={disabled} onChange={(values) => set({ values })} />
    </Card>
    <Advanced label={`Changed by hand${Object.keys(use.overrides).length > 0 ? ` (${Object.keys(use.overrides).length})` : ''}`}>
      <Text size="sm" c="dimmed">Replaces parts of the pattern for this incident only. The names are the ones from “Steps”.</Text>
      <StructuredValueField label="Changes" value={use.overrides} disabled={disabled} onChange={(next) => set({ overrides: Object.keys(asRecord(next)).length > 0 ? next : undefined })} />
      {!disabled && <div>
        <Button size="xs" variant="light" disabled={!expanded?.yaml} onClick={() => onChange({ ...recipes, [id]: asRecord(parse(expanded!.yaml)) })}>Edit the steps freely</Button>
        <Text size="sm" c="dimmed" mt={4}>Turns this into an ordinary incident. New versions of the pattern do not reach it any more.</Text>
      </div>}
    </Advanced>
  </>;
}
