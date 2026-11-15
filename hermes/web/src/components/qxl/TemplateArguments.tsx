import { Button, Select, Stack, TextInput } from '@mantine/core';
import type { AssetCatalog, ComponentParam } from '../../api/types';
import { asRecord } from '../../model/qxlDocument';
import { ValueField } from '../fields/ValueField';

const sources: Record<string, string> = {
  item: 'hephaestus.items', mob: 'aether.mobs', event: 'qxl.events', quest: 'qxl.quests', namedLocation: 'qxl.locations'
};

function templateArgumentField(name: string, type: string): ComponentParam {
  return {
    name, required: true, description: 'Template argument', defaultValue: '',
    javaType: type, optionsSource: sources[type],
    editorKind: type === 'list' ? 'raw' : type === 'location' ? 'location' : type === 'number' ? 'number' : type === 'boolean' ? 'boolean' : 'string'
  };
}

export function TemplateValueField({ label, spec, value, assets, disabled, onChange }: {
  label: string; spec: unknown; value: unknown; assets: AssetCatalog; disabled: boolean; onChange: (next: unknown) => void;
}) {
  const type = String(asRecord(spec).type ?? spec);
  const param = templateArgumentField(label, type);
  if (type === 'text') return <TextInput label={label} value={String(value ?? '')} disabled={disabled}
    onChange={(event) => onChange(event.currentTarget.value)} />;
  if (type === 'boolean') return <Select label={label} data={['true', 'false']} clearable
    value={typeof value === 'boolean' ? String(value) : null} disabled={disabled}
    onChange={(next) => onChange(next == null ? undefined : next === 'true')} />;
  return <ValueField label={label} kind={param.editorKind} param={param} value={value ?? (type === 'list' ? [] : undefined)}
    assets={assets} disabled={disabled} onChange={onChange} />;
}

export function TemplateArguments({ definitions, name, value, assets, disabled, forwardParameters = [], onChange }: {
  definitions: Record<string, unknown>; name: string; value: unknown; assets: AssetCatalog; disabled: boolean;
  forwardParameters?: string[];
  onChange: (args: Record<string, unknown>) => void;
}) {
  const parameters = asRecord(asRecord(definitions[name]).parameters);
  const argumentsMap = asRecord(value);
  if (!Object.hasOwn(definitions, name)) return <ValueField label="Arguments" kind="raw" value={value ?? {}}
    disabled={disabled} assets={assets} onChange={(next) => onChange(asRecord(next))} />;
  return <Stack gap="xs">
    {Object.entries(parameters).map(([key, spec]) => {
      const type = String(asRecord(spec).type ?? spec);
      const value = Object.hasOwn(argumentsMap, key) ? argumentsMap[key] : asRecord(spec).default;
      const forwarded = forwardParameters.length > 0 && typeof value === 'string'
        ? /^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$/.exec(value)?.[1]
        : undefined;
      const update = (next: unknown) => {
        const updated = { ...argumentsMap };
        if (next == null || (next === '' && type !== 'text')) delete updated[key];
        else updated[key] = next;
        onChange(updated);
      };
      return <Stack key={key} gap={4}>
        {!forwarded && <TemplateValueField label={key} spec={spec} value={value} assets={assets} disabled={disabled} onChange={update} />}
        {forwardParameters.length > 0 && <Select label={`Forward a parameter to ${key}`}
          value={forwarded ?? null} data={forwarded && !forwardParameters.includes(forwarded) ? [...forwardParameters, forwarded] : forwardParameters}
          searchable clearable disabled={disabled} onChange={(next) => update(next ? '${' + next + '}' : undefined)} />}
        {type === 'list' && value == null && <Button size="compact-xs" variant="subtle" disabled={disabled}
          onClick={() => update([])}>Use an empty list for {key}</Button>}
        {Object.hasOwn(asRecord(spec), 'default') && Object.hasOwn(argumentsMap, key) &&
          <Button size="compact-xs" variant="subtle" disabled={disabled} onClick={() => update(undefined)}>Use default for {key}</Button>}
      </Stack>;
    })}
  </Stack>;
}

