import { ColorInput } from '@mantine/core';
import { curveProblems, setCurveInYaml } from '../../lib/statCurve';
import { readTranslation } from '../../lib/translations';
import { asRecord } from '../../lib/values';
import { plainText } from '../../model/describe';
import { Card, EditorFrame, OtherFields, useYamlForm } from '../editor/EditorFrame';
import { AssetMultiSelect, AssetSelect, assetChoices } from '../fields/AssetSelect';
import { LocalizedText } from '../fields/LocalizedText';
import { StatCurveEditor } from '../fields/StatCurveEditor';
import type { WorkspaceProps } from '../workspaces';

const KNOWN = ['displayName', 'description', 'color', 'defaultTraitline', 'traitlines', 'disciplines', 'attributeCurves'];
const STATS = ['max_health', 'advantage_physical', 'advantage_magical', 'resistance_physical', 'resistance_magical', 'penetration_physical', 'penetration_magical',
  'stat_health_regen', 'stat_healingpower', 'stat_crit_chance', 'stat_crit_damage', 'stat_cdr', 'stat_tenacity', 'stat_energy', 'stat_energy_regen'].map((stat) => `minecraft:${stat}`);

export function HecateClassWorkspace({ selectedPath, yaml, assets, disabled, onYamlChange }: WorkspaceProps) {
  const { data, error, update, patch } = useYamlForm(yaml, onYamlChange);
  const listField = data.disciplines != null ? 'disciplines' : 'traitlines';
  const traitlines: string[] = Array.isArray(data[listField]) ? data[listField].map(String) : [];
  const choices = assetChoices(assets.hecateTraitlines).map((choice) => ({ ...choice, value: choice.value.replace(/\.ya?ml$/, '') }));
  const start = String(data.defaultTraitline ?? '');
  const problems = [!data.displayName && 'Give the class a name.', !start && 'Choose the traitline new characters start with.', start && !traitlines.includes(start) && 'The traitline to start with is not one of this class.'].filter((problem) => typeof problem === 'string' && problem !== '') as string[];
  return (
    <EditorFrame title={plainText(readTranslation(data.displayName).en) || selectedPath || 'New class'} path={selectedPath} yaml={yaml} disabled={disabled} error={error} onYamlChange={onYamlChange} sections={[
      {
        id: 'about', label: 'About', problems, render: () => <>
          <Card title="About">
            <LocalizedText label="Name" value={data.displayName} disabled={disabled} onChange={(value) => update('displayName', value)} />
            <LocalizedText label="Description" long value={data.description} disabled={disabled} onChange={(value) => update('description', value)} />
            <ColorInput label="Color" w={200} value={String(data.color ?? '#ffffff')} disabled={disabled} onChangeEnd={(value) => update('color', value)} />
          </Card>
          <Card title="Traitlines">
            <AssetMultiSelect label="Players can choose from" choices={choices} value={traitlines} disabled={disabled} onChange={(value) => update(listField, value)} />
            <AssetSelect label="New characters start with" choices={choices.filter((choice) => traitlines.includes(choice.value))} value={start} disabled={disabled} onChange={(value) => update('defaultTraitline', value)} />
          </Card>
          <OtherFields data={data} known={KNOWN} disabled={disabled} onChange={patch} />
        </>
      },
      {
        id: 'stats', label: 'Stats', problems: curveProblems(data.attributeCurves), render: () => (
          <Card title="Stats by level" hint="Drag the round points to set the first and the last level, and the diamond to bend the curve. Traitlines cannot change a stat that has a curve here.">
            <StatCurveEditor curves={asRecord(data.attributeCurves)} disabled={disabled} addable={STATS} onChange={(attribute, curve) => onYamlChange(setCurveInYaml(yaml, attribute, curve))} />
          </Card>
        )
      }
    ]} />
  );
}
