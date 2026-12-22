-- Flyway 도입 시점의 stage DB 스키마(mysqldump --no-data)를 그대로 옮긴 것이다.
-- 이미 운영 중인 DB는 baseline(V1)으로 표시되어 이 파일을 실행하지 않고, 빈 DB에서만 실행된다.
-- tb_club과 tb_student가 서로를 참조하므로 FK 검사를 끄고 만든다.

SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `tb_account` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `email` varchar(255) NOT NULL,
  `password` varchar(255) NOT NULL,
  `role` enum('ADMIN','ROOT','USER') NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `object_id` bigint DEFAULT NULL,
  `object_type` varchar(255) DEFAULT NULL,
  `status` varchar(255) NOT NULL DEFAULT 'ACTIVE',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK53com612iic0m9jcsay8i32rt` (`email`),
  KEY `idx_account_object` (`object_id`,`object_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_api_key` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `description` varchar(500) DEFAULT NULL,
  `expires_at` datetime(6) NOT NULL,
  `rate_limit_capacity` bigint NOT NULL,
  `rate_limit_refill_duration_seconds` bigint NOT NULL,
  `rate_limit_refill_tokens` bigint NOT NULL,
  `scopes` json NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `value` binary(16) NOT NULL,
  `account_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK6qvs9use8nqc5xlx43u7psdry` (`value`),
  UNIQUE KEY `UKr0329sf03ipfy78k76yq4pq5r` (`account_id`),
  UNIQUE KEY `uk_api_key_account_id` (`account_id`),
  KEY `idx_api_key_expires_at` (`expires_at`),
  CONSTRAINT `FK58k7y0jk2bw85dslcmbsqcrrg` FOREIGN KEY (`account_id`) REFERENCES `tb_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_application` (
  `id` varchar(255) NOT NULL,
  `name` varchar(255) NOT NULL,
  `account_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `fk_application_account` (`account_id`),
  CONSTRAINT `fk_application_account` FOREIGN KEY (`account_id`) REFERENCES `tb_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_client` (
  `id` varchar(255) NOT NULL,
  `client_name` varchar(255) DEFAULT NULL,
  `redirect_urls` text,
  `secret` varchar(255) DEFAULT NULL,
  `account_id` bigint NOT NULL,
  `service_name` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_client_account_id` (`account_id`),
  KEY `idx_client_client_name` (`client_name`),
  KEY `idx_client_service_name` (`service_name`),
  CONSTRAINT `FK1k49d2wqaqph7ufp9wlwt4s72` FOREIGN KEY (`account_id`) REFERENCES `tb_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_client_scope` (
  `client_id` varchar(255) NOT NULL,
  `scope` varchar(255) NOT NULL,
  PRIMARY KEY (`client_id`,`scope`),
  KEY `idx_client_scope_scope` (`scope`),
  CONSTRAINT `fk_client_scope_client` FOREIGN KEY (`client_id`) REFERENCES `tb_client` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_club` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) NOT NULL,
  `type` enum('AUTONOMOUS_CLUB','JOB_CLUB','MAJOR_CLUB') NOT NULL,
  `leader_id` bigint DEFAULT NULL,
  `founded_year` int NOT NULL,
  `status` varchar(50) NOT NULL,
  `abolished_year` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKhlofrthp0qf2fem4owf2vb0al` (`name`),
  KEY `FKtq8vw5rxc83jjrkc2svyh1lj1` (`leader_id`),
  CONSTRAINT `FKtq8vw5rxc83jjrkc2svyh1lj1` FOREIGN KEY (`leader_id`) REFERENCES `tb_student` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_event` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `target_url` varchar(2048) NOT NULL,
  `secret` varchar(64) NOT NULL,
  `account_id` bigint NOT NULL,
  `is_active` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime(6) NOT NULL,
  `verification_status` varchar(255) NOT NULL DEFAULT 'VERIFIED',
  PRIMARY KEY (`id`),
  KEY `fk_webhook_account` (`account_id`),
  CONSTRAINT `fk_webhook_account` FOREIGN KEY (`account_id`) REFERENCES `tb_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_event_type` (
  `event_id` bigint NOT NULL,
  `event` varchar(50) NOT NULL,
  KEY `fk_event_type_event_id` (`event_id`),
  CONSTRAINT `fk_event_type_event_id` FOREIGN KEY (`event_id`) REFERENCES `tb_event` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_webhook_event_webhook` FOREIGN KEY (`event_id`) REFERENCES `tb_event` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_oauth_consent` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `account_id` bigint NOT NULL,
  `client_id` varchar(255) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_oauth_consent_account_client` (`account_id`,`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_oauth_consent_scope` (
  `consent_id` bigint NOT NULL,
  `scope` varchar(255) NOT NULL,
  KEY `consent_id` (`consent_id`),
  CONSTRAINT `tb_oauth_consent_scope_ibfk_1` FOREIGN KEY (`consent_id`) REFERENCES `tb_oauth_consent` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_oauth_scope` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scope_name` varchar(255) NOT NULL,
  `description` varchar(255) NOT NULL,
  `application_id` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_application_scope_name` (`application_id`,`scope_name`),
  CONSTRAINT `fk_thirdparty_scope_application` FOREIGN KEY (`application_id`) REFERENCES `tb_application` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `description` text NOT NULL,
  `name` varchar(100) NOT NULL,
  `club_id` bigint DEFAULT NULL,
  `start_year` int NOT NULL DEFAULT '0',
  `end_year` int DEFAULT NULL,
  `status` varchar(10) NOT NULL DEFAULT 'ACTIVE',
  `icon_key` varchar(300) DEFAULT NULL,
  `deployment_url` varchar(300) DEFAULT NULL,
  `applied_by_id` bigint DEFAULT NULL,
  `delegated_deletion_requester_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FK2rwb51glqodefj5anx0mdl60t` (`club_id`),
  KEY `fk_project_applied_by` (`applied_by_id`),
  CONSTRAINT `FK2rwb51glqodefj5anx0mdl60t` FOREIGN KEY (`club_id`) REFERENCES `tb_club` (`id`),
  CONSTRAINT `fk_project_applied_by` FOREIGN KEY (`applied_by_id`) REFERENCES `tb_student` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_category` (
  `project_id` bigint NOT NULL,
  `category` varchar(50) NOT NULL,
  PRIMARY KEY (`project_id`,`category`),
  KEY `idx_project_category_category` (`category`),
  CONSTRAINT `fk_project_category_project` FOREIGN KEY (`project_id`) REFERENCES `tb_project` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_deletion_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pending_project_id` bigint DEFAULT NULL,
  `processed_at` datetime(6) DEFAULT NULL,
  `project_id` bigint NOT NULL,
  `requested_at` datetime(6) NOT NULL,
  `requested_by_id` bigint NOT NULL,
  `project_name` varchar(100) NOT NULL,
  `reject_reason` varchar(500) DEFAULT NULL,
  `request_status` enum('ACCEPTED','PENDING','REJECTED') NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_project_deletion_request_pending` (`pending_project_id`),
  KEY `idx_project_deletion_request_status` (`request_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_edit_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `original_project_id` bigint DEFAULT NULL,
  `requested_by_id` bigint NOT NULL,
  `name` varchar(100) NOT NULL,
  `description` text NOT NULL,
  `start_year` int NOT NULL,
  `icon_key` varchar(300) DEFAULT NULL,
  `deployment_url` varchar(300) DEFAULT NULL,
  `club_id` bigint DEFAULT NULL,
  `request_status` varchar(255) NOT NULL,
  `reject_reason` varchar(500) DEFAULT NULL,
  `requested_at` datetime(6) NOT NULL,
  `processed_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `club_id` (`club_id`),
  KEY `idx_project_edit_request_original_project_id` (`original_project_id`),
  KEY `idx_project_edit_request_requested_by_id` (`requested_by_id`),
  KEY `idx_project_edit_request_status` (`request_status`),
  CONSTRAINT `tb_project_edit_request_ibfk_1` FOREIGN KEY (`original_project_id`) REFERENCES `tb_project` (`id`),
  CONSTRAINT `tb_project_edit_request_ibfk_2` FOREIGN KEY (`requested_by_id`) REFERENCES `tb_student` (`id`),
  CONSTRAINT `tb_project_edit_request_ibfk_3` FOREIGN KEY (`club_id`) REFERENCES `tb_club` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_edit_request_category` (
  `project_edit_request_id` bigint NOT NULL,
  `category` varchar(50) NOT NULL,
  PRIMARY KEY (`project_edit_request_id`,`category`),
  KEY `idx_project_edit_request_category_category` (`category`),
  CONSTRAINT `fk_project_edit_request_category_request` FOREIGN KEY (`project_edit_request_id`) REFERENCES `tb_project_edit_request` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_edit_request_participant` (
  `project_edit_request_id` bigint NOT NULL,
  `student_id` bigint NOT NULL,
  PRIMARY KEY (`project_edit_request_id`,`student_id`),
  KEY `student_id` (`student_id`),
  CONSTRAINT `tb_project_edit_request_participant_ibfk_1` FOREIGN KEY (`project_edit_request_id`) REFERENCES `tb_project_edit_request` (`id`),
  CONSTRAINT `tb_project_edit_request_participant_ibfk_2` FOREIGN KEY (`student_id`) REFERENCES `tb_student` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_edit_request_repository` (
  `project_edit_request_id` bigint NOT NULL,
  `repository_url` varchar(300) NOT NULL,
  PRIMARY KEY (`project_edit_request_id`,`repository_url`),
  CONSTRAINT `tb_project_edit_request_repository_ibfk_1` FOREIGN KEY (`project_edit_request_id`) REFERENCES `tb_project_edit_request` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_edit_request_tech_stack` (
  `project_edit_request_id` bigint NOT NULL,
  `tech_stack_name` varchar(50) NOT NULL,
  PRIMARY KEY (`project_edit_request_id`,`tech_stack_name`),
  CONSTRAINT `tb_project_edit_request_tech_stack_ibfk_1` FOREIGN KEY (`project_edit_request_id`) REFERENCES `tb_project_edit_request` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_participant` (
  `project_id` bigint NOT NULL,
  `student_id` bigint NOT NULL,
  PRIMARY KEY (`project_id`,`student_id`),
  KEY `FKekqb7pk1k2rrd1w6ka6ux80v5` (`student_id`),
  CONSTRAINT `FK3w5gb9c3yt1ub5nr4m5oukj6x` FOREIGN KEY (`project_id`) REFERENCES `tb_project` (`id`),
  CONSTRAINT `FKekqb7pk1k2rrd1w6ka6ux80v5` FOREIGN KEY (`student_id`) REFERENCES `tb_student` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_repository` (
  `project_id` bigint NOT NULL,
  `repository_url` varchar(300) NOT NULL,
  KEY `fk_project_repository_project` (`project_id`),
  CONSTRAINT `fk_project_repository_project` FOREIGN KEY (`project_id`) REFERENCES `tb_project` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_project_tech_stack` (
  `project_id` bigint NOT NULL,
  `tech_stack_name` varchar(50) NOT NULL,
  KEY `fk_project_tech_stack_project` (`project_id`),
  CONSTRAINT `fk_project_tech_stack_project` FOREIGN KEY (`project_id`) REFERENCES `tb_project` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_server_health_check` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `server_type` enum('OAUTH_AUTHORIZATION','OAUTH_USERINFO','OPENAPI','WEB') NOT NULL,
  `status` enum('DEPLOYING','NO_DATA','OPERATIONAL','OUTAGE') NOT NULL,
  `response_time_ms` bigint DEFAULT NULL,
  `checked_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_server_health_check_checked_at` (`checked_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_server_lifecycle_event` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `server_type` enum('OAUTH_AUTHORIZATION','OAUTH_USERINFO','OPENAPI','WEB') NOT NULL,
  `event_type` enum('STARTED','STOPPED') NOT NULL,
  `occurred_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_server_lifecycle_event_server_occurred` (`server_type`,`occurred_at`),
  KEY `idx_server_lifecycle_event_occurred_at` (`occurred_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_server_status_change` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `server_type` enum('OAUTH_AUTHORIZATION','OAUTH_USERINFO','OPENAPI','WEB') NOT NULL,
  `previous_status` enum('DEPLOYING','NO_DATA','OPERATIONAL','OUTAGE') DEFAULT NULL,
  `current_status` enum('DEPLOYING','NO_DATA','OPERATIONAL','OUTAGE') NOT NULL,
  `changed_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_server_status_change_server_changed` (`server_type`,`changed_at`),
  KEY `idx_server_status_change_changed_at` (`changed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_server_status_hourly` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `server_type` enum('OAUTH_AUTHORIZATION','OAUTH_USERINFO','OPENAPI','WEB') NOT NULL,
  `hour_start` datetime(6) NOT NULL,
  `status` enum('DEPLOYING','NO_DATA','OPERATIONAL','OUTAGE') NOT NULL,
  `total_count` int NOT NULL,
  `success_count` int NOT NULL,
  `avg_response_time_ms` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_server_status_hourly_server_hour` (`server_type`,`hour_start`),
  KEY `idx_server_status_hourly_hour_start` (`hour_start`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_student` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `room_number` int DEFAULT NULL,
  `email` varchar(25) NOT NULL,
  `major` enum('AI','SMART_IOT','SW_DEVELOPMENT') DEFAULT NULL,
  `specialty` varchar(50) DEFAULT NULL,
  `name` varchar(10) NOT NULL,
  `role` enum('DORMITORY_MANAGER','GENERAL_STUDENT','GRADUATE','STUDENT_COUNCIL','WITHDRAWN') NOT NULL,
  `sex` enum('MAN','WOMAN') NOT NULL,
  `student_class` int DEFAULT NULL,
  `student_grade` int DEFAULT NULL,
  `student_number` int DEFAULT NULL,
  `autonomous_club_id` bigint DEFAULT NULL,
  `major_club_id` bigint DEFAULT NULL,
  `github_id` varchar(39) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKdp78bvkp4ia93ihqk3gq5acla` (`email`),
  UNIQUE KEY `uk_student_number` (`student_grade`,`student_class`,`student_number`),
  KEY `idx_student_major_club_id` (`major_club_id`),
  KEY `idx_student_autonomous_club_id` (`autonomous_club_id`),
  CONSTRAINT `FK4lx38e37hf6rqtvjm9cx4xtua` FOREIGN KEY (`major_club_id`) REFERENCES `tb_club` (`id`),
  CONSTRAINT `FKhh8k6ahrs9v2gw5h1mlcthkew` FOREIGN KEY (`autonomous_club_id`) REFERENCES `tb_club` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_student_data_edit_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `student_id` bigint NOT NULL,
  `request_student_number` tinyint(1) NOT NULL DEFAULT '0',
  `request_dormitory_room_number` tinyint(1) NOT NULL DEFAULT '0',
  `request_major_club` tinyint(1) NOT NULL DEFAULT '0',
  `request_autonomous_club` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_student_data_edit_request_student_id` (`student_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `tb_teacher` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(10) NOT NULL,
  `email` varchar(100) NOT NULL,
  `department` varchar(255) NOT NULL,
  `description` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_teacher_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET FOREIGN_KEY_CHECKS = 1;
