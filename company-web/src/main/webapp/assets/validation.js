(() => {
  function message(input) {
    const validity = input.validity;
    if (validity.valueMissing) return input.type === 'checkbox' ? 'Potvrdite izbor.' : input.type === 'file' ? 'Izaberite datoteku.' : 'Popunite ovo polje.';
    if (validity.typeMismatch) return input.type === 'email' ? 'Unesite ispravnu adresu e-pošte.' : 'Unesite ispravnu vrijednost.';
    if (validity.badInput) return 'Unesite ispravan broj ili datum.';
    if (validity.rangeUnderflow) return 'Najmanja dozvoljena vrijednost je ' + input.min + '.';
    if (validity.rangeOverflow) return 'Najveća dozvoljena vrijednost je ' + input.max + '.';
    if (validity.stepMismatch) return 'Unesite vrijednost u dozvoljenom koraku.';
    if (validity.tooShort) return 'Unesite najmanje ' + input.minLength + ' znakova.';
    if (validity.tooLong) return 'Unesite najviše ' + input.maxLength + ' znakova.';
    if (validity.patternMismatch) return 'Unesite vrijednost u traženom obliku.';
    return '';
  }
  document.addEventListener('invalid', event => {
    const input = event.target;
    if (!input.setCustomValidity || input.validity.customError) return;
    const text = message(input);
    if (text) { input.dataset.localizedValidation = 'true'; input.setCustomValidity(text); }
  }, true);
  document.addEventListener('input', event => {
    const input = event.target;
    if (input.dataset.localizedValidation) { input.setCustomValidity(''); delete input.dataset.localizedValidation; }
  }, true);
  document.addEventListener('change', event => {
    const input = event.target;
    if (input.dataset.localizedValidation) { input.setCustomValidity(''); delete input.dataset.localizedValidation; }
  }, true);
})();
