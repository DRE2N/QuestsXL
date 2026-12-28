import { expect, test } from 'bun:test';
import { budgetProblems, withShare } from '../src/components/authoring/BudgetEditor';
import { groupIssues } from '../src/components/authoring/BundleReport';
import type { BundleIssue } from '../src/model/authoring';
import { missingValues, shownParameters, type PatternVersion } from '../src/model/patterns';

test('a further share keeps the budget valid', () => {
  const shares = Object.fromEntries(withShare([['1', 40], ['5', 100]]));
  expect(shares).toEqual({ 1: 40, 5: 70, 10: 100 });
  expect(budgetProblems({ size: 'event', shares })).toEqual([]);
  expect(budgetProblems({ size: 'none', shares: { 1: 50, 5: 50 } })).toHaveLength(2);
});

test('only asks for the parameters that a choice needs', () => {
  const parameter = { type: 'text', required: true, minimum: 0, maximum: 0 };
  const version = { parameters: [{ ...parameter, id: 'where', label: 'Where', fallback: 'fixed' }, { ...parameter, id: 'route', type: 'route', label: 'Route', when: { where: 'fixed' } }] } as unknown as PatternVersion;
  expect(missingValues(version, {}).map(({ id }) => id)).toEqual(['route']);
  expect(missingValues(version, { route: { center: { x: 1 } } })).toHaveLength(1);
  expect(shownParameters(version, { where: 'region' }).map(({ id }) => id)).toEqual(['where']);
  expect(missingValues(version, { where: 'region' })).toEqual([]);
});

test('puts equal problems together, errors first', () => {
  const issue = (title: string, error: boolean, path: string, affects: string[]): BundleIssue => ({ error, title, message: path, type: 'events', path: 'camp.yml', at: '', affects });
  const groups = groupIssues([issue('Missing translation', false, 'a', ['A']), issue('Missing translation', false, 'b', ['A', 'B']), issue('Not found', true, 'c', [])]);
  expect(groups.map(({ title, count, affects }) => [title, count, affects])).toEqual([['Not found', 1, []], ['Missing translation', 2, ['A', 'B']]]);
});
