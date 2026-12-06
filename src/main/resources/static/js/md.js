/* Chuyển Markdown đơn giản (tiêu đề, danh sách, bảng, in đậm, trích dẫn) thành HTML an toàn.
 * Dùng: <pre class="md-src" hidden>...</pre><div class="md-out"></div>
 * Thẻ [[room:ID]] (AI gắn sau phòng nó chọn) thành nút "Đặt phòng này" nếu <pre> có data-book-base
 * (đường dẫn trang xác nhận đã điền ngày và số khách); không có thì thẻ bị bỏ. */
(function () {
  var bookBase = '';
  function esc(s) {
    return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
  }
  // id chỉ gồm chữ số (đã khớp \d+), đường dẫn lấy từ máy chủ và được mã hóa nên không chèn được mã lạ
  function roomButton(match, id) {
    if (!bookBase) return '';
    return ' <a class="btn btn-sm btn-book inline-book" href="' + esc(bookBase) + '&amp;roomId=' + id + '">Đặt phòng này</a>';
  }
  function inline(s) {
    return esc(s).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>').replace(/`(.+?)`/g, '<code>$1</code>')
      .replace(/\*(?=\S)(.+?)(?<=\S)\*/g, '<em>$1</em>')
      .replace(/\[\[\s*room\s*:\s*(\d+)\s*\]\]/gi, roomButton);
  }
  function render(text) {
    var html = '', inList = false, inTable = false;
    function close() {
      if (inList) { html += '</ul>'; inList = false; }
      if (inTable) { html += '</tbody></table>'; inTable = false; }
    }
    text.split('\n').forEach(function (line) {
      var t = line.trim(), m;
      if (!t) { close(); return; }
      if (/^-{3,}$/.test(t)) { close(); html += '<hr>'; return; }
      if ((m = t.match(/^(#{1,4})\s+(.*)/))) {
        close();
        var n = Math.min(m[1].length + 1, 5);
        html += '<h' + n + '>' + inline(m[2]) + '</h' + n + '>';
        return;
      }
      if (t.charAt(0) === '|') {
        if (/^\|[\s:|-]+\|?$/.test(t)) return; // dòng phân cách của bảng
        var cells = t.replace(/^\||\|$/g, '').split('|');
        if (!inTable) { close(); html += '<table><tbody>'; inTable = true; }
        html += '<tr>' + cells.map(function (c) { return '<td>' + inline(c.trim()) + '</td>'; }).join('') + '</tr>';
        return;
      }
      if ((m = t.match(/^[-*]\s+(.*)/))) {
        if (!inList) { close(); html += '<ul>'; inList = true; }
        html += '<li>' + inline(m[1]) + '</li>';
        return;
      }
      close();
      if (t.charAt(0) === '>') { html += '<blockquote>' + inline(t.replace(/^>\s?/, '')) + '</blockquote>'; return; }
      html += '<p>' + inline(t) + '</p>';
    });
    close();
    return html;
  }
  document.querySelectorAll('.md-src').forEach(function (src) {
    var out = src.nextElementSibling;
    bookBase = src.getAttribute('data-book-base') || '';
    if (out) out.innerHTML = render(src.textContent);
  });
})();
