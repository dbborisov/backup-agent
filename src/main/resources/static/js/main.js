(function() {
  function toast(msg, level) {
    var bar = document.createElement('div');
    bar.className = 'toast ' + (level || 'info');
    bar.textContent = msg;
    document.body.appendChild(bar);
    setTimeout(function() { bar.classList.add('show'); }, 10);
    setTimeout(function() { bar.classList.remove('show'); bar.remove(); }, 5000);
  }

  window.addEventListener('error', function(e) {
    toast('JS error: ' + (e.message || e.error), 'error');
    console.error(e);
  });
  window.addEventListener('unhandledrejection', function(e) {
    toast('Promise error: ' + e.reason, 'error');
    console.error(e);
  });
})();
