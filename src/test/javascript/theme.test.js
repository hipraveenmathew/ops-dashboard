/*
 * TODO-231: light/dark theme toggle.
 *
 * AC-1 toggle button, AC-2 data-theme + CSS variables (no colours in JS), AC-3
 * persistence in localStorage, AC-4 dark by default with the OS setting ignored.
 */
const fs = require('fs');
const path = require('path');
const {
  loadApp, requireApp, createFakeApi, readIndexHtml, THEME_STORAGE_KEY, APP_PATH
} = require('./setup/loadApp');

const CSS_PATH = path.join(path.dirname(APP_PATH), 'style.css');
const COLOUR_LITERAL = /#[0-9a-fA-F]{3}(?:[0-9a-fA-F]{3})?(?:[0-9a-fA-F]{2})?(?![\w-])|\brgba?\(|\bhsla?\(/;

function theme(document) {
  return document.documentElement.getAttribute('data-theme');
}

function toggle(document) {
  return document.getElementById('theme-toggle');
}

/** Top-level CSS rules as { selector, body }, comments stripped. */
function cssRules() {
  const css = fs.readFileSync(CSS_PATH, 'utf8').replace(/\/\*[\s\S]*?\*\//g, '');
  const rules = [];
  const re = /([^{}]+)\{([^{}]*)\}/g;
  let match;
  while ((match = re.exec(css)) !== null) {
    rules.push({ selector: match[1].replace(/\s+/g, ' ').trim(), body: match[2] });
  }
  return rules;
}

function customProperties(body) {
  return Array.from(body.matchAll(/(--[\w-]+)\s*:/g), (m) => m[1]).sort();
}

// Exact selectors only: a scoped rule such as `:root[data-theme="dark"] .bar` is not a
// theme block and must not escape the hardcoded-colour check.
const isDarkBlock = (rule) => rule.selector === ':root, :root[data-theme="dark"]';
const isLightBlock = (rule) => rule.selector === ':root[data-theme="light"]';

afterEach(() => {
  jest.restoreAllMocks();
  delete window.matchMedia;
});

describe('AC-1: toggle button in the header', () => {
  test('#theme-toggle is a plain button inside the header', async () => {
    const { document } = await loadApp();
    const button = toggle(document);
    expect(button.tagName).toBe('BUTTON');
    expect(button.getAttribute('type')).toBe('button');
    expect(document.getElementById('app-header').contains(button)).toBe(true);
  });

  test('clicking switches dark to light and back, and the label names the theme you will get', async () => {
    const { document } = await loadApp();
    expect(theme(document)).toBe('dark');
    expect(toggle(document).textContent).toBe('Light theme');

    toggle(document).click();
    expect(theme(document)).toBe('light');
    expect(toggle(document).textContent).toBe('Dark theme');

    toggle(document).click();
    expect(theme(document)).toBe('dark');
    expect(toggle(document).textContent).toBe('Light theme');
  });

  test('the aria-label names the theme you will get in both states', async () => {
    const { document } = await loadApp();
    expect(toggle(document).getAttribute('aria-label')).toBe('Switch to light theme');
    toggle(document).click();
    expect(toggle(document).getAttribute('aria-label')).toBe('Switch to dark theme');
  });

  test('switching the theme does not refetch any data', async () => {
    const { document, api } = await loadApp();
    const before = api.calls.length;
    toggle(document).click();
    await Promise.resolve();
    expect(api.calls.length).toBe(before);
  });
});

describe('AC-2: data-theme and CSS variables, no colour in JavaScript', () => {
  test('the theme is set as data-theme on the <html> element', async () => {
    const { document } = await loadApp();
    expect(document.documentElement.hasAttribute('data-theme')).toBe(true);
    toggle(document).click();
    expect(document.documentElement.getAttribute('data-theme')).toBe('light');
  });

  test('chart elements carry no fill or style attribute, so colour comes from CSS classes', async () => {
    const { document } = await loadApp();
    const shapes = document.querySelectorAll('#chart-on-time rect, #chart-on-time text, #chart-tickets rect, #chart-tickets text');
    expect(shapes.length).toBeGreaterThan(0);
    shapes.forEach((el) => {
      expect(el.hasAttribute('fill')).toBe(false);
      expect(el.hasAttribute('style')).toBe(false);
    });
  });

  test('app.js contains no colour literals', () => {
    const source = fs.readFileSync(APP_PATH, 'utf8');
    expect(source).not.toMatch(COLOUR_LITERAL);
  });

  test('style.css defines the same custom properties for the dark and the light theme', () => {
    const rules = cssRules();
    const dark = rules.find(isDarkBlock);
    const light = rules.find(isLightBlock);
    expect(dark).toBeDefined();
    expect(light).toBeDefined();
    expect(customProperties(dark.body).length).toBeGreaterThan(0);
    expect(customProperties(light.body)).toEqual(customProperties(dark.body));
  });

  test('no colour is hardcoded in style.css outside the two theme blocks', () => {
    const offenders = cssRules()
      .filter((rule) => !isDarkBlock(rule) && !isLightBlock(rule))
      .filter((rule) => COLOUR_LITERAL.test(rule.body))
      .map((rule) => rule.selector);
    expect(offenders).toEqual([]);
  });

  test('chart bars, labels and values are coloured through CSS variables', () => {
    const rules = cssRules();
    ['.chart-svg .bar', '.chart-svg .bar.warn', '.chart-svg .bar-label', '.chart-svg .bar-value'].forEach((selector) => {
      const rule = rules.find((r) => r.selector === selector);
      expect(rule).toBeDefined();
      expect(rule.body).toMatch(/fill:\s*var\(--[\w-]+\)/);
    });
  });
});

describe('AC-3: the choice is persisted in localStorage', () => {
  test('clicking stores the new theme', async () => {
    const { document } = await loadApp();
    toggle(document).click();
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('light');
    toggle(document).click();
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark');
  });

  test('a stored light theme is restored on load', async () => {
    const { document } = await loadApp({ storedTheme: 'light' });
    expect(theme(document)).toBe('light');
    expect(toggle(document).textContent).toBe('Dark theme');
  });

  test('an unknown stored value falls back to dark', async () => {
    const { document } = await loadApp({ storedTheme: 'purple' });
    expect(theme(document)).toBe('dark');
  });

  test('when localStorage throws, the app still loads in dark and the toggle still works', async () => {
    const getItem = jest.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked'); });
    const setItem = jest.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked'); });
    const { document } = await loadApp();
    expect(getItem).toHaveBeenCalledWith(THEME_STORAGE_KEY);
    expect(theme(document)).toBe('dark');
    toggle(document).click();
    expect(setItem).toHaveBeenCalledWith(THEME_STORAGE_KEY, 'light');
    expect(theme(document)).toBe('light');
    expect(document.getElementById('status-line').textContent).toBe('');
  });

  test('a theme saved in another window is applied here', async () => {
    const { document } = await loadApp();
    window.dispatchEvent(new StorageEvent('storage', { key: THEME_STORAGE_KEY, newValue: 'light' }));
    expect(theme(document)).toBe('light');
    expect(toggle(document).textContent).toBe('Dark theme');
  });

  test('storage events for other keys leave the theme alone', async () => {
    const { document } = await loadApp();
    window.dispatchEvent(new StorageEvent('storage', { key: 'something-else', newValue: 'light' }));
    expect(theme(document)).toBe('dark');
  });
});

describe('a page without the toggle button', () => {
  test('still applies the theme and loads the dashboard data', async () => {
    const html = readIndexHtml();
    document.body.innerHTML = html.match(/<body>([\s\S]*)<\/body>/)[1].replace(/<script[^>]*><\/script>/g, '');
    document.getElementById('theme-toggle').remove();
    document.documentElement.removeAttribute('data-theme');
    localStorage.clear();

    const api = createFakeApi();
    const app = requireApp().initApp(document, api.fetchImpl);
    await app.ready;

    expect(theme(document)).toBe('dark');
    expect(document.querySelector('#kpi-on-time .kpi-value').textContent).toBe('93.7%');
    expect(document.getElementById('status-line').textContent).toBe('');
  });
});

describe('AC-4: dark by default, the OS setting is ignored', () => {
  test('opens in dark with nothing stored, even when the OS prefers light', async () => {
    window.matchMedia = jest.fn((query) => ({
      matches: query.includes('light'),
      media: query,
      addEventListener() {},
      removeEventListener() {},
      addListener() {},
      removeListener() {}
    }));
    const { document } = await loadApp();
    expect(theme(document)).toBe('dark');
    expect(toggle(document).textContent).toBe('Light theme');
    expect(window.matchMedia).not.toHaveBeenCalled();
  });

  test('style.css has no prefers-color-scheme media query', () => {
    expect(fs.readFileSync(CSS_PATH, 'utf8')).not.toMatch(/prefers-color-scheme/);
  });
});

describe('resolveTheme', () => {
  test('keeps light and dark, and turns anything else into dark', () => {
    const { resolveTheme } = requireApp();
    expect(resolveTheme('light')).toBe('light');
    expect(resolveTheme('dark')).toBe('dark');
    expect(resolveTheme(null)).toBe('dark');
    expect(resolveTheme(undefined)).toBe('dark');
    expect(resolveTheme('purple')).toBe('dark');
  });
});
