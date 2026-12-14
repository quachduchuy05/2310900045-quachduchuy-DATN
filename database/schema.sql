-- =============================================================
-- Staygo: cấu trúc cơ sở dữ liệu cho MySQL 8
-- Các bảng: bookings, homestays, payments, reviews, rooms, trip_plans, users
--
-- Chạy sau create-database.sql (đang chọn database staygo).
-- Chỉ cần khi muốn tạo bảng bằng tay: ứng dụng cũng tự tạo bảng
-- khi chạy lần đầu (spring.jpa.hibernate.ddl-auto=update).
-- File này sinh từ các entity; SchemaScriptTests kiểm tra nó còn khớp code.
-- =============================================================

    create table bookings (
        check_in date not null,
        check_out date not null,
        guests integer not null,
        total_price decimal(14,0) not null,
        created_at datetime(6),
        id bigint not null auto_increment,
        room_id bigint not null,
        transfer_reported_at datetime(6),
        user_id bigint not null,
        note varchar(500),
        status enum ('CANCELLED','COMPLETED','PAID','PENDING') not null,
        primary key (id)
    ) engine=InnoDB;

    create table homestays (
        active bit not null,
        approval_requested_at datetime(6),
        created_at datetime(6),
        host_id bigint not null,
        id bigint not null auto_increment,
        review_summary_key varchar(60),
        rejection_reason varchar(300),
        city varchar(100) not null,
        name varchar(150) not null,
        amenities varchar(500),
        review_summary varchar(2000),
        address varchar(255) not null,
        description TEXT,
        image_url varchar(255),
        primary key (id)
    ) engine=InnoDB;

    create table payments (
        amount decimal(14,0) not null,
        booking_id bigint not null,
        created_at datetime(6),
        id bigint not null auto_increment,
        paid_at datetime(6),
        method varchar(10),
        response_code varchar(10),
        bank_code varchar(30),
        bank_transaction_id varchar(50),
        txn_ref varchar(50) not null,
        vnp_transaction_no varchar(50),
        status enum ('FAILED','PENDING','SUCCESS') not null,
        primary key (id)
    ) engine=InnoDB;

    create table refunds (
        amount decimal(14,0) not null,
        booking_id bigint not null,
        completed_at datetime(6),
        created_at datetime(6),
        id bigint not null auto_increment,
        reference varchar(100),
        receiver_account varchar(200),
        reason varchar(300) not null,
        primary key (id)
    ) engine=InnoDB;

    create table reviews (
        rating integer not null,
        booking_id bigint not null,
        created_at datetime(6),
        homestay_id bigint not null,
        id bigint not null auto_increment,
        user_id bigint not null,
        comment varchar(1000),
        primary key (id)
    ) engine=InnoDB;

    create table rooms (
        available bit not null,
        capacity integer not null,
        price_per_night decimal(12,0) not null,
        homestay_id bigint not null,
        id bigint not null auto_increment,
        name varchar(100) not null,
        description TEXT,
        image_url varchar(255),
        primary key (id)
    ) engine=InnoDB;

    create table trip_plans (
        budget decimal(14,0),
        days integer not null,
        created_at datetime(6),
        id bigint not null auto_increment,
        user_id bigint not null,
        destination varchar(100) not null,
        interests varchar(500),
        content TEXT,
        primary key (id)
    ) engine=InnoDB;

    create table users (
        enabled bit not null,
        google_only bit,
        created_at datetime(6),
        host_requested_at datetime(6),
        id bigint not null auto_increment,
        phone varchar(20),
        google_id varchar(64),
        email varchar(100) not null,
        full_name varchar(100) not null,
        password varchar(255) not null,
        role enum ('ADMIN','HOST','USER') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_booking_room_dates 
       on bookings (room_id, check_in, check_out);

    alter table payments 
       add constraint UK4ep1o8bar8umvb8vdt3f1awyu unique (txn_ref);

    alter table payments
       add constraint uk_payments_bank_transaction_id unique (bank_transaction_id);

    alter table reviews 
       add constraint UK3p9j9vyr1qofbcxju65es206r unique (booking_id);

    alter table users 
       add constraint UKovh8xmu9ac27t18m56gri58i1 unique (google_id);

    alter table users 
       add constraint UK6dotkott2kjsp8vw4d0m25fb7 unique (email);

    alter table bookings 
       add constraint FKrgoycol97o21kpjodw1qox4nc 
       foreign key (room_id) 
       references rooms (id);

    alter table bookings 
       add constraint FKeyog2oic85xg7hsu2je2lx3s6 
       foreign key (user_id) 
       references users (id);

    alter table homestays 
       add constraint FK5uyctsq6lf22s2wh4wrysgjg6 
       foreign key (host_id) 
       references users (id);

    alter table payments 
       add constraint FKc52o2b1jkxttngufqp3t7jr3h 
       foreign key (booking_id) 
       references bookings (id);

    alter table reviews 
       add constraint FK28an517hrxtt2bsg93uefugrm 
       foreign key (booking_id) 
       references bookings (id);

    alter table reviews 
       add constraint FK2lkm02m7rqdpwofhgw9jvifnv 
       foreign key (homestay_id) 
       references homestays (id);

    alter table reviews 
       add constraint FKcgy7qjc1r99dp117y9en6lxye 
       foreign key (user_id) 
       references users (id);

    alter table rooms 
       add constraint FKim4efd3anql8a2l8wuumy98wm 
       foreign key (homestay_id) 
       references homestays (id);

    alter table trip_plans 
       add constraint FKbmly4beva2ojcevvinyll1ccw 
       foreign key (user_id) 
       references users (id);

    alter table refunds
       add constraint fk_refunds_booking
       foreign key (booking_id)
       references bookings (id);
