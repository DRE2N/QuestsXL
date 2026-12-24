import { useMemo } from 'react';
import { Text } from '@mantine/core';
import { lineDiff } from '../../model/lineDiff';

const MARKS = { added: '+', removed: '−', same: '', gap: '⋯' };

export function DiffView({ before, after }: { before: string; after: string }) {
  const lines = useMemo(() => lineDiff(before, after), [before, after]);
  if (lines.length === 0) return <Text size="sm" c="dimmed">Both versions are the same.</Text>;
  return (
    <div className="diffView" role="table" aria-label="Changed lines">
      {lines.map((line, index) => (
        <div key={index} role="row" className={`diffLine ${line.kind}`}>
          <span role="cell" className="diffNumber">{line.line ?? ''}</span>
          <span role="cell" className="diffMark" aria-label={line.kind === 'added' ? 'added' : line.kind === 'removed' ? 'removed' : undefined}>{MARKS[line.kind]}</span>
          <span role="cell">{line.text || ' '}</span>
        </div>
      ))}
    </div>
  );
}
