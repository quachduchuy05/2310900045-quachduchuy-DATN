/* Trình chiếu đầu trang chủ và thanh menu trong suốt */
(function () {
  var topbar = document.querySelector('.topbar');
  function updateTopbar() {
    if (topbar) topbar.classList.toggle('scrolled', window.scrollY > 40);
  }
  window.addEventListener('scroll', updateTopbar, { passive: true });
  updateTopbar();

  var root = document.querySelector('.showcase');
  if (!root) return;
  var slides = root.querySelectorAll('.slide');
  if (slides.length < 2) return;

  var dots = root.querySelectorAll('.dot');
  var counter = root.querySelector('.slide-current');
  var current = 0;
  var timer = null;
  var DELAY = 1500; // thời gian mỗi ảnh, sửa thì sửa cả "slide-progress" trong style.css
  var reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  function show(index) {
    current = (index + slides.length) % slides.length;
    slides.forEach(function (slide, i) {
      var active = i === current;
      slide.classList.toggle('active', active);
      // slide đang ẩn không được nhận focus hay được trình đọc màn hình đọc
      slide.inert = !active;
    });
    dots.forEach(function (dot, i) {
      dot.classList.toggle('active', i === current);
      dot.setAttribute('aria-current', i === current ? 'true' : 'false');
    });
    if (counter) counter.textContent = ('0' + (current + 1)).slice(-2);
  }

  function stop() {
    clearTimeout(timer);
    root.classList.remove('playing');
  }

  // Tạm dừng khi người dùng đang xem hoặc thao tác trong khu vực này
  function paused() {
    return reduced || document.hidden || root.matches(':focus-within') || root.dataset.hover === 'true';
  }

  function play() {
    stop();
    if (paused()) return;
    void root.offsetWidth; // chạy lại thanh tiến trình từ đầu
    root.classList.add('playing');
    timer = setTimeout(function () { show(current + 1); play(); }, DELAY);
  }

  function go(index) { show(index); play(); }

  root.querySelector('[data-prev]').addEventListener('click', function () { go(current - 1); });
  root.querySelector('[data-next]').addEventListener('click', function () { go(current + 1); });
  dots.forEach(function (dot, i) { dot.addEventListener('click', function () { go(i); }); });

  // chỉ dừng khi rê chuột vào phần chữ và nút, không phải cả màn hình
  root.querySelectorAll('.slide-info > *, .slide-controls').forEach(function (el) {
    el.addEventListener('mouseenter', function () { root.dataset.hover = 'true'; stop(); });
    el.addEventListener('mouseleave', function () { root.dataset.hover = 'false'; play(); });
  });
  root.addEventListener('focusin', stop);
  root.addEventListener('focusout', function () { setTimeout(play, 0); });
  document.addEventListener('visibilitychange', play);

  root.addEventListener('keydown', function (e) {
    if (e.target.matches('input, textarea, select')) return;
    if (e.key === 'ArrowLeft') show(current - 1);
    if (e.key === 'ArrowRight') show(current + 1);
  });

  var startX = null;
  root.addEventListener('touchstart', function (e) { startX = e.touches[0].clientX; }, { passive: true });
  root.addEventListener('touchend', function (e) {
    if (startX === null) return;
    var dx = e.changedTouches[0].clientX - startX;
    startX = null;
    if (Math.abs(dx) > 60) go(current + (dx < 0 ? 1 : -1));
  }, { passive: true });

  show(0);
  play();
})();
