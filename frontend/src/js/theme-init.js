(function () {
  const saved = localStorage.getItem('nrc_dark_mode');
  const isDark = saved === 'dark' || (!saved && window.matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.classList.toggle('dark', isDark);
  document.documentElement.classList.toggle('light', !isDark);
  document.documentElement.style.backgroundColor = isDark ? '#020617' : '#faf8ff';
})();
