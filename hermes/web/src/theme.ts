import { createTheme, defaultVariantColorsResolver, type MantineColorsTuple, type VariantColorsResolver } from '@mantine/core';

// Neutral, barely warm greys. Every surface, border and text colour comes from this ramp:
// 0 text, 2 dimmed, 4 border, 6 inputs, 7 panels, 8 canvas, 9 wells (code, terminal).
const basalt: MantineColorsTuple = ['#ebe8e3', '#cfcbc5', '#a19c95', '#807b75', '#3d3a37', '#32302d', '#272523', '#1d1c1a', '#151413', '#0e0d0d'];
// The two crest colours: gold marks what is active or primary, crimson is kept for errors and destructive actions.
const gold: MantineColorsTuple = ['#faf2de', '#f3e3bb', '#ecd394', '#e5c26d', '#dcb04f', '#cb9a37', '#a97d2a', '#836022', '#5d451b', '#3a2c13'];
const crimson: MantineColorsTuple = ['#fae7e4', '#f3cbc5', '#eba99f', '#e48b80', '#dc6f63', '#c74e44', '#a83a34', '#86302c', '#612523', '#3c1917'];
// Status and data colours, muted so that they sit on the greys without glowing.
const moss: MantineColorsTuple = ['#eef3e6', '#d9e4c9', '#c2d3aa', '#abc28b', '#95b170', '#7b9858', '#627b46', '#4c6037', '#374528', '#242d1b'];
const copper: MantineColorsTuple = ['#fbeee3', '#f4d7be', '#edbf98', '#e6a873', '#dd9153', '#c5763a', '#9f5e2f', '#7b4a27', '#58361f', '#372317'];
const steel: MantineColorsTuple = ['#ebeff1', '#d3dbdf', '#b9c5cb', '#a0b0b8', '#889ba5', '#6d818b', '#566770', '#435157', '#323c40', '#21282a'];
const heather: MantineColorsTuple = ['#f3ecf3', '#e2d3e2', '#cfb8cf', '#bd9fbd', '#aa87aa', '#8f6d8f', '#725772', '#594558', '#403340', '#2a222a'];

const color = (name: string, shade: number) => `var(--mantine-color-${name}-${shade})`;
const tint = (name: string, amount: number) => `color-mix(in srgb, ${color(name, 4)} ${amount}%, transparent)`;

// Buttons and badges without an explicit colour stay neutral, so gold only appears on filled primary actions.
const variantColorResolver: VariantColorsResolver = (input) => {
  const resolved = defaultVariantColorsResolver(input);
  const name = input.color || input.theme.primaryColor;
  if (!(name in input.theme.colors)) return resolved;
  const neutral = name === input.theme.primaryColor || name === 'gray' || name === 'dark';
  switch (input.variant) {
    case 'filled':
      if (name === input.theme.primaryColor) return { ...resolved, background: color(name, 4), hover: color(name, 3), color: color('dark', 9) };
      return { ...resolved, background: color(name, neutral ? 5 : 6), hover: color(name, neutral ? 4 : 5), color: color(neutral ? 'dark' : name, 0) };
    case 'light':
      return neutral
        ? { ...resolved, background: color('dark', 5), hover: color('dark', 4), color: color('dark', 0) }
        : { ...resolved, background: tint(name, 14), hover: tint(name, 22), color: color(name, 2) };
    case 'subtle':
      return neutral
        ? { ...resolved, hover: color('dark', 5), color: color('dark', 1) }
        : { ...resolved, hover: tint(name, 14), color: color(name, 3) };
    case 'outline':
      return neutral
        ? { ...resolved, border: `1px solid ${color('dark', 4)}`, hover: color('dark', 6), color: color('dark', 2) }
        : { ...resolved, border: `1px solid ${tint(name, 45)}`, hover: tint(name, 10), color: color(name, 3) };
    default:
      return resolved;
  }
};

export const theme = createTheme({
  colors: {
    dark: basalt,
    gray: ['#f4f2ee', '#ebe8e3', '#dbd7d1', '#cfcbc5', '#b7b2ab', '#a19c95', '#807b75', '#5c5853', '#3d3a37', '#272523'],
    gold,
    red: crimson,
    pink: crimson,
    green: moss,
    lime: moss,
    teal: moss,
    yellow: copper,
    orange: copper,
    blue: steel,
    cyan: steel,
    indigo: steel,
    grape: heather,
    violet: heather
  },
  primaryColor: 'gold',
  primaryShade: 4,
  autoContrast: true,
  black: '#0e0d0d',
  white: '#ebe8e3',
  variantColorResolver,
  fontFamily: '"Segoe UI Variable Text", "Segoe UI", system-ui, -apple-system, sans-serif',
  fontFamilyMonospace: '"JetBrains Mono", "Cascadia Code", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace',
  headings: {
    fontFamily: '"Alegreya Sans", "Segoe UI", system-ui, sans-serif',
    fontWeight: '700',
    sizes: {
      h1: { fontSize: '30px', lineHeight: '1.15' },
      h2: { fontSize: '23px', lineHeight: '1.2' },
      h3: { fontSize: '18px', lineHeight: '1.25' }
    }
  },
  radius: { xs: '2px', sm: '3px', md: '4px', lg: '6px', xl: '8px' },
  defaultRadius: 'sm',
  components: {
    Badge: { defaultProps: { variant: 'light', radius: 'sm' }, styles: { root: { textTransform: 'none', fontWeight: 500, letterSpacing: 0 } } },
    Button: { styles: { label: { fontWeight: 500 } } },
    Paper: { defaultProps: { radius: 'md' } },
    Modal: { defaultProps: { radius: 'lg', overlayProps: { backgroundOpacity: 0.65 } } },
    Tooltip: { defaultProps: { color: 'dark.4', openDelay: 250 } }
  }
});
