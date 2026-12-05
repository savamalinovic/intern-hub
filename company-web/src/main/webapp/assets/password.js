(() => {
  const form = document.getElementById('password-form');
  if (!form) return;
  const current = form.elements.namedItem('currentPassword');
  const next = form.elements.namedItem('newPassword');
  const confirmation = form.elements.namedItem('confirmPassword');
  function validate() {
    for (const input of [current, next, confirmation]) {
      input.setCustomValidity(new TextEncoder().encode(input.value).length > 72
        ? 'Unesite kraću lozinku (najviše 72 UTF-8 bajta).' : '');
    }
    if (!next.validationMessage && next.value && next.value === current.value)
      next.setCustomValidity('Nova lozinka mora se razlikovati od trenutne.');
    if (!next.validationMessage && next.value && !next.value.trim())
      next.setCustomValidity('Lozinka mora sadržati bar jedan znak koji nije razmak.');
    if (!confirmation.validationMessage && confirmation.value !== next.value)
      confirmation.setCustomValidity('Nove lozinke moraju biti jednake.');
  }
  form.addEventListener('input', validate);
  form.addEventListener('submit', event => {
    validate();
    if (!form.reportValidity()) event.preventDefault();
  });
})();
