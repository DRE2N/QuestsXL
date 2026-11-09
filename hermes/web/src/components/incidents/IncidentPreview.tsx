import { useEffect, useState } from 'react';
import { Alert, Button, Group, List, Modal, Select, Stack, Table, Text, TextInput } from '@mantine/core';
import { api } from '../../api/client';

type Recipe = { id: string; automatic: boolean; slots: string[] };
type Site = { id: string; world: string; x: number; y: number; z: number };
type Preview = {
  recipe: string;
  seed: string;
  bindings: Record<string, Site>;
  rejected: { site: string; reason: string }[];
  searchLimited: boolean;
};

export function IncidentPreview() {
  const [open, setOpen] = useState(false);
  const [recipes, setRecipes] = useState<Recipe[]>([]);
  const [diagnostics, setDiagnostics] = useState<string[]>([]);
  const [recipe, setRecipe] = useState<string | null>(null);
  const [seed, setSeed] = useState('1');
  const [center, setCenter] = useState('');
  const [result, setResult] = useState<Preview | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [pending, setPending] = useState(false);

  useEffect(() => {
    if (!open) return;
    let active = true;
    setLoading(true);
    setError('');
    api<{ recipes: Recipe[]; diagnostics: string[] }>('/api/incidents').then(data => {
      if (!active) return;
      setRecipes(data.recipes);
      setDiagnostics(data.diagnostics);
      setRecipe(previous => data.recipes.find(item => item.id === previous)?.id ?? data.recipes[0]?.id ?? null);
    }).catch((cause: Error) => {
      if (!active) return;
      setRecipes([]);
      setRecipe(null);
      setDiagnostics([]);
      setError(cause.message);
    }).finally(() => {
      if (active) setLoading(false);
    });
    return () => { active = false; };
  }, [open]);

  const preview = async () => {
    if (!recipe || pending) return;
    setPending(true);
    setResult(null);
    setError('');
    try {
      setResult(await api<Preview>('/api/incidents/preview', {
        method: 'POST',
        body: JSON.stringify({ recipe, seed: seed.trim(), center: center.trim() })
      }));
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Preview failed.');
    } finally {
      setPending(false);
    }
  };

  const bindings = Object.entries(result?.bindings ?? {}).sort(([a], [b]) =>
    a === b ? 0 : a === 'center' ? -1 : b === 'center' ? 1 : a.localeCompare(b));

  return (
    <>
      <Button variant="light" onClick={() => { setResult(null); setOpen(true); }}>Preview an incident</Button>
      <Modal opened={open} onClose={() => setOpen(false)} title="Incident placement preview" size="lg"
        closeOnClickOutside={!pending} closeOnEscape={!pending} withCloseButton={!pending}>
        <Stack>
          <Text size="sm">Preview a recipe against the current site catalog. Live starts also check loaded chunks and cooldowns. Automatic starts require nearby players.</Text>
          {loading && <Text role="status">Loading incident recipes…</Text>}
          {!loading && !error && recipes.length === 0 && <Text>No recipes are loaded from incidents.yml.</Text>}
          {diagnostics.length > 0 && <Alert title="Catalog issues" color="yellow">
            <List size="sm">{diagnostics.map((message, index) => <List.Item key={index}>{message}</List.Item>)}</List>
          </Alert>}
          {error && <Alert title="Incident preview unavailable" color="red" role="alert">{error}</Alert>}
          {recipes.length > 0 && <form onSubmit={event => { event.preventDefault(); void preview(); }}>
            <Stack gap="sm">
              <Select label="Recipe" data={recipes.map(item => item.id)} value={recipe} allowDeselect={false}
                onChange={setRecipe} disabled={loading || pending} />
              <TextInput label="Seed" value={seed} onChange={event => setSeed(event.currentTarget.value)}
                required disabled={loading || pending} />
              <TextInput label="Center site ID (optional)" value={center} onChange={event => setCenter(event.currentTarget.value)}
                disabled={loading || pending} />
              <Group><Button type="submit" loading={pending} disabled={loading || !recipe}>Preview placement</Button></Group>
            </Stack>
          </form>}
          {result && <Stack gap="xs" aria-live="polite">
            <Text fw={600}>{result.recipe}, seed {result.seed}</Text>
            {bindings.length === 0 ? <Text>No compatible layout was found.</Text> :
              <Table.ScrollContainer minWidth={370}>
                <Table>
                  <Table.Thead><Table.Tr><Table.Th>Slot</Table.Th><Table.Th>Named site</Table.Th><Table.Th>Location</Table.Th></Table.Tr></Table.Thead>
                  <Table.Tbody>{bindings.map(([slot, site]) => <Table.Tr key={slot}>
                    <Table.Td>{slot}</Table.Td><Table.Td>{site.id}</Table.Td>
                    <Table.Td>{site.world} ({site.x}, {site.y}, {site.z})</Table.Td>
                  </Table.Tr>)}</Table.Tbody>
                </Table>
              </Table.ScrollContainer>}
            {result.searchLimited && <Text size="sm">The preview reached its search limit. Try another seed or a center site ID.</Text>}
            {result.rejected.length > 0 && <details>
              <summary>Rejected centers examined ({result.rejected.length})</summary>
              <List size="sm">{result.rejected.map(item =>
                <List.Item key={item.site}>{item.site} — {item.reason}</List.Item>)}</List>
            </details>}
          </Stack>}
        </Stack>
      </Modal>
    </>
  );
}
