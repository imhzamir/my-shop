'use strict';
// Loaded in <head> before the page is drawn, so a dark page never flashes white.
// Follows the computer's setting until the user picks a theme; the choice is kept in this browser.
(() => {
  const root = document.documentElement, system = matchMedia('(prefers-color-scheme: dark)');
  const saved = () => { try { return localStorage.getItem('theme'); } catch { return null; } };
  const apply = () => {
    const pick = saved();
    root.dataset.theme = pick === 'dark' || pick === 'light' ? pick : system.matches ? 'dark' : 'light';
    const next = root.dataset.theme === 'dark' ? 'Switch to light theme' : 'Switch to dark theme';
    document.querySelectorAll('.theme').forEach(b => { b.title = next; b.setAttribute('aria-label', next); });
  };
  apply();
  system.addEventListener('change', apply);
  addEventListener('storage', apply); // other open tabs follow
  document.addEventListener('DOMContentLoaded', apply);
  document.addEventListener('click', e => {
    if (!e.target.closest('.theme')) return;
    const next = root.dataset.theme === 'dark' ? 'light' : 'dark';
    try { localStorage.setItem('theme', next); apply(); } catch { root.dataset.theme = next; }
  });
})();
