/* Hỗ trợ trang thanh toán: đếm ngược giữ phòng, sao chép thông tin chuyển khoản, tự cập nhật trạng thái đơn. */
(function () {
  function pad(n) { return (n < 10 ? '0' : '') + n; }

  // data-countdown = số giây còn lại do máy chủ tính, không phụ thuộc đồng hồ của máy khách
  document.querySelectorAll('[data-countdown]').forEach(function (el) {
    var end = Date.now() + Number(el.getAttribute('data-countdown')) * 1000;
    var timer = setInterval(tick, 1000);
    function tick() {
      var left = Math.max(0, Math.round((end - Date.now()) / 1000));
      el.textContent = pad(Math.floor(left / 60)) + ':' + pad(left % 60);
      if (left > 0) return;
      clearInterval(timer);
      // Máy chủ cũng từ chối thanh toán quá hạn; ở đây chỉ báo sớm cho khách
      document.querySelectorAll('[data-pay-action]').forEach(function (b) {
        b.setAttribute('disabled', '');
        b.style.pointerEvents = 'none';
        b.style.opacity = '.5';
      });
      document.querySelectorAll('[data-expired]').forEach(function (m) { m.hidden = false; });
    }
    tick();
  });

  function copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      // trình duyệt có thể từ chối quyền bộ nhớ tạm, khi đó dùng cách cũ
      return navigator.clipboard.writeText(text).catch(function () { return copyBySelection(text); });
    }
    return copyBySelection(text);
  }

  function copyBySelection(text) {
    var area = document.createElement('textarea');
    area.value = text;
    area.style.position = 'fixed';
    area.style.opacity = '0';
    document.body.appendChild(area);
    area.select();
    var ok = document.execCommand('copy');
    area.remove();
    return ok ? Promise.resolve() : Promise.reject(new Error('copy'));
  }

  document.querySelectorAll('[data-copy]').forEach(function (button) {
    var label = button.textContent;
    button.addEventListener('click', function () {
      copyText(button.getAttribute('data-copy')).then(
        function () { button.textContent = 'Đã chép'; },
        function () { button.textContent = 'Không chép được'; }
      ).then(function () {
        setTimeout(function () { button.textContent = label; }, 1500);
      });
    });
  });

  // Trạng thái đổi (Admin xác nhận tiền, đơn tự hủy, đã trả ở tab khác) thì tải lại trang
  var watch = document.querySelector('[data-poll]');
  if (watch) {
    var url = watch.getAttribute('data-poll');
    var initial = watch.getAttribute('data-state');
    setInterval(function () {
      if (document.hidden) return;
      fetch(url, { headers: { Accept: 'application/json' }, credentials: 'same-origin' })
        .then(function (r) { return r.ok ? r.json() : null; })
        .then(function (data) {
          if (data && data.state && data.state !== initial) location.reload();
        })
        .catch(function () { /* mất mạng hoặc hết phiên: thử lại ở lần sau */ });
    }, 8000);
  }

  document.querySelectorAll('[data-print]').forEach(function (button) {
    button.addEventListener('click', function () { window.print(); });
  });
})();
