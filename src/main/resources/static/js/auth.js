/* Alt + key clicks the link that shows it. Enter submits the form as usual. */
document.querySelectorAll('[data-key]').forEach(el => {
  const key = el.dataset.key;
  el.setAttribute('aria-keyshortcuts', 'Alt+' + key.toUpperCase());
  el.insertAdjacentHTML('beforeend', `<kbd class="hint" aria-hidden="true">Alt ${key.toUpperCase()}</kbd>`);
  document.addEventListener('keydown', e => {
    if (e.altKey && !e.ctrlKey && !e.metaKey && e.code === 'Key' + key.toUpperCase()) { e.preventDefault(); el.click(); }
  });
});

/* Keeps the last company used here, so its code only has to be typed once on this device. */
const company = document.body.dataset.company, codeInput = document.querySelector('#companyCode');
if (company) localStorage.setItem('forgeboard-company', company);
if (codeInput && !codeInput.value) codeInput.value = localStorage.getItem('forgeboard-company') || '';
