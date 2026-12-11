-- Chạy một lần trên schema của dispatch-service đang có bảng team_location_log,
-- sau khi dừng bản backend cũ và trước khi khởi động bản mới.
-- Đặt search_path theo DISPATCH_DB_SCHEMA trước khi chạy nếu dùng schema riêng.
-- Nếu có log trỏ tới assignment không tồn tại, PostgreSQL sẽ hủy toàn bộ ALTER TABLE.
ALTER TABLE team_location_log
    ADD CONSTRAINT fk_team_location_log_assignment
        FOREIGN KEY (assignment_id) REFERENCES assignments (id),
    DROP COLUMN campaign_team_id;
