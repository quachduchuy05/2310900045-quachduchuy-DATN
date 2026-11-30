-- Chạy bằng tài khoản có quyền quản trị (ví dụ root).
CREATE DATABASE IF NOT EXISTS staygo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- (Tùy chọn) tài khoản riêng cho ứng dụng: bỏ dấu "--" và đổi mật khẩu trước khi chạy.
-- CREATE USER 'staygo'@'localhost' IDENTIFIED BY 'DoiMatKhauNay';
-- GRANT ALL PRIVILEGES ON staygo.* TO 'staygo'@'localhost';

USE staygo;
