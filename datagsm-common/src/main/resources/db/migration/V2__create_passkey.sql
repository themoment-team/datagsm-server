CREATE TABLE `tb_passkey` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `account_id` bigint NOT NULL,
  `credential_id` varbinary(1023) NOT NULL,
  `public_key` blob NOT NULL,
  `attestation_object` blob NOT NULL,
  `signature_count` bigint NOT NULL,
  `uv_initialized` bit(1) NOT NULL,
  `backup_eligible` bit(1) NOT NULL,
  `backup_state` bit(1) NOT NULL,
  `transports` varchar(255) NOT NULL,
  `label` varchar(50) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `last_used_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_passkey_credential_id` (`credential_id`),
  KEY `idx_passkey_account_id` (`account_id`),
  CONSTRAINT `fk_passkey_account` FOREIGN KEY (`account_id`) REFERENCES `tb_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
