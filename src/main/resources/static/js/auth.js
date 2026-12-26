/* Alt + key clicks the link that shows it. Enter submits the form as usual. */
document.querySelectorAll('[data-key]').forEach(el => {
  const key = el.dataset.key;
  el.setAttribute('aria-keyshortcuts', 'Alt+' + key.toUpperCase());
  el.insertAdjacentHTML('beforeend', `<kbd class="hint" aria-hidden="true">Alt ${key.toUpperCase()}</kbd>`);
  document.addEventListener('keydown', e => {
    if (e.altKey && !e.ctrlKey && !e.metaKey && e.code === 'Key' + key.toUpperCase()) { e.preventDefault(); el.click(); }
  });
});
