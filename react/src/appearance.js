/**
 * Laila 61-6901 (Member 2): appearance settings: day / night mode and a solid-colour chat wallpaper.
 * Both are stored in localStorage, so each phone keeps its own choice.
 * They only change <html> attributes and one CSS variable; theme.css does the rest.
 */
const THEME_KEY = 'whatup.theme';
const WALL_KEY = 'whatup.wallpaper';

// Laila 61-6901 (Member 2): the wallpaper choices. Solid colours from the palette (white, teal, grey, black) and tints between them.
// tone = colour of the text drawn on top of the wallpaper (times, dividers).
export const WALLPAPERS = [
  { id: 'default', label: 'Default', color: null, tone: null },
  { id: 'white', label: 'White', color: '#ffffff', tone: 'light' },
  { id: 'mist', label: 'Mist', color: '#e8eff0', tone: 'light' },
  { id: 'sage', label: 'Sage', color: '#c6d6d9', tone: 'light' },
  { id: 'teal', label: 'Teal', color: '#8dadb3', tone: 'light' },
  { id: 'grey', label: 'Grey', color: '#6a6a6a', tone: 'dark' },
  { id: 'ink', label: 'Ink', color: '#1a2123', tone: 'dark' },
  { id: 'black', label: 'Black', color: '#000000', tone: 'dark' },
];

const root = document.documentElement;
let bound = false;   // React StrictMode runs effects twice in development

// Laila 61-6901 (Member 2): uses the saved mode, or the device's own setting the first time.
function savedTheme() {
  const value = localStorage.getItem(THEME_KEY);
  if (value === 'day' || value === 'night') return value;
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'night' : 'day';
}

// Laila 61-6901 (Member 2): switches day/night and remembers it.
export function setTheme(theme) {
  root.dataset.theme = theme;
  localStorage.setItem(THEME_KEY, theme);
  // Phone browsers colour their address bar with this.
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', theme === 'night' ? '#000000' : '#8dadb3');
  syncControls();
}

// Laila 61-6901 (Member 2): changes the chat background colour and remembers it.
export function setWallpaper(id) {
  const choice = WALLPAPERS.find(w => w.id === id) || WALLPAPERS[0];
  if (choice.color) {
    root.style.setProperty('--wall', choice.color);
    root.dataset.wallTone = choice.tone;
  } else {
    root.style.removeProperty('--wall');
    delete root.dataset.wallTone;
  }
  root.dataset.wall = choice.id;
  localStorage.setItem(WALL_KEY, choice.id);
  syncControls();
}

/** Laila 61-6901 (Member 2): runs before React renders, so the page never flashes the wrong colours. */
export function applySavedAppearance() {
  root.dataset.theme = savedTheme();
  setWallpaper(localStorage.getItem(WALL_KEY) || 'default');
  setTheme(root.dataset.theme);
}

// Laila 61-6901 (Member 2): updates the buttons to show the selected mode and wallpaper.
function syncControls() {
  const night = root.dataset.theme === 'night';
  const toggle = document.getElementById('themeToggle');
  if (toggle) {
    toggle.textContent = night ? '☀' : '☾';
    toggle.title = night ? 'Switch to day mode' : 'Switch to night mode';
    toggle.setAttribute('aria-label', toggle.title);
  }
  document.querySelectorAll('[data-theme-choice]').forEach(button => {
    const selected = button.dataset.themeChoice === root.dataset.theme;
    button.classList.toggle('selected', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
  document.querySelectorAll('[data-wallpaper]').forEach(button => {
    const selected = button.dataset.wallpaper === root.dataset.wall;
    button.classList.toggle('selected', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
}

/** Laila 61-6901 (Member 2): connects the buttons to the functions above, once the chat markup exists. */
export function bindAppearanceControls() {
  if (bound) return;
  bound = true;
  const swatches = document.getElementById('wallpaperSwatches');
  if (swatches && !swatches.childElementCount) {
    for (const wall of WALLPAPERS) {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'swatch';
      button.dataset.wallpaper = wall.id;
      const chip = document.createElement('i');
      // "Default" previews the current theme's own wallpaper.
      chip.style.background = wall.color || 'var(--wall-default)';
      button.append(chip, wall.label);
      button.addEventListener('click', () => setWallpaper(wall.id));
      swatches.append(button);
    }
  }
  document.getElementById('themeToggle')?.addEventListener('click', () => setTheme(root.dataset.theme === 'night' ? 'day' : 'night'));
  document.querySelectorAll('[data-theme-choice]').forEach(button => button.addEventListener('click', () => setTheme(button.dataset.themeChoice)));
  const dialog = document.getElementById('appearanceDialog');
  document.getElementById('appearanceButton')?.addEventListener('click', () => {
    if (typeof dialog.showModal === 'function') dialog.showModal(); else dialog.setAttribute('open', '');
  });
  syncControls();
}
