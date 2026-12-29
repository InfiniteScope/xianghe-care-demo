-- InnoDB, MySQL 8. 每条关键关联同时校验院区和业务主键。
CREATE TABLE IF NOT EXISTS site (
 id BIGINT PRIMARY KEY, name VARCHAR(80) NOT NULL, phone VARCHAR(32) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS person (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, name VARCHAR(40) NOT NULL,
 age INT NOT NULL CHECK(age BETWEEN 1 AND 120), gender VARCHAR(2) NOT NULL, level VARCHAR(8) NOT NULL,
 document_no VARCHAR(28) NOT NULL, UNIQUE KEY uq_person_document(site_id,document_no),
 UNIQUE KEY (site_id,id), KEY(site_id,name), FOREIGN KEY (site_id) REFERENCES site(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS account (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL,
 username VARCHAR(40) NOT NULL UNIQUE, password_hash VARCHAR(100) NOT NULL,
 name VARCHAR(40) NOT NULL, role VARCHAR(12) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 activated BOOLEAN NOT NULL DEFAULT TRUE, reset_pending BOOLEAN NOT NULL DEFAULT FALSE, last_login_at DATETIME,
 supervisor BOOLEAN NOT NULL DEFAULT FALSE, session_epoch INT NOT NULL DEFAULT 0,
 person_id BIGINT, UNIQUE KEY (site_id,id), UNIQUE KEY (site_id,person_id,role),
 FOREIGN KEY(site_id) REFERENCES site(id), FOREIGN KEY(site_id,person_id) REFERENCES person(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS room (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, floor INT NOT NULL, room_no VARCHAR(12) NOT NULL,
 UNIQUE KEY (site_id,id), UNIQUE KEY(site_id,room_no), FOREIGN KEY(site_id) REFERENCES site(id)
) ENGINE=InnoDB;

-- 仅提交时串行检查本床。空闲状态由有效入住单推导。
CREATE TABLE IF NOT EXISTS bed (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, room_id BIGINT NOT NULL, position_no INT NOT NULL,
 UNIQUE KEY(site_id,id), UNIQUE KEY(site_id,room_id,position_no),
 FOREIGN KEY(site_id,room_id) REFERENCES room(site_id,id)
) ENGINE=InnoDB;

-- 历史结束后生成列为 NULL，唯一索引只约束在住数据。
CREATE TABLE IF NOT EXISTS stay (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, person_id BIGINT NOT NULL, bed_id BIGINT NOT NULL,
 nurse_id BIGINT NOT NULL, admitted_by BIGINT NOT NULL, admitted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 discharged_at DATETIME, discharged_by BIGINT, settled_at DATETIME, shared BOOLEAN NOT NULL DEFAULT FALSE,
 -- settled_at 是对账确认时刻，不表示款项已付清。
 moved_out_on DATE, contact_name VARCHAR(40) NOT NULL, contact_phone VARCHAR(15) NOT NULL,
 admission_age INT NOT NULL, admission_level VARCHAR(8) NOT NULL,
 active_bed BIGINT GENERATED ALWAYS AS (IF(discharged_at IS NULL,bed_id,NULL)) STORED,
 active_person BIGINT GENERATED ALWAYS AS (IF(discharged_at IS NULL,person_id,NULL)) STORED,
 UNIQUE KEY(site_id,id), UNIQUE KEY(site_id,active_bed), UNIQUE KEY(site_id,active_person),
 KEY(site_id,person_id,admitted_at), KEY(site_id,nurse_id),
 CHECK ((discharged_at IS NULL AND settled_at IS NULL AND discharged_by IS NULL)
     OR (discharged_at IS NOT NULL AND settled_at IS NOT NULL AND discharged_by IS NOT NULL AND shared=FALSE)),
 FOREIGN KEY(site_id,person_id) REFERENCES person(site_id,id), FOREIGN KEY(site_id,bed_id) REFERENCES bed(site_id,id),
 FOREIGN KEY(site_id,nurse_id) REFERENCES account(site_id,id), FOREIGN KEY(site_id,admitted_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,discharged_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS stay_difference (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL,
 item VARCHAR(80) NOT NULL, amount DECIMAL(10,2) NOT NULL CHECK(amount <> 0), transferred BOOLEAN NOT NULL,
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS care_record (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL,
 author_id BIGINT NOT NULL, kind VARCHAR(40) NOT NULL, summary VARCHAR(500) NOT NULL,
 internal_note VARCHAR(500) NOT NULL DEFAULT '', happened_at DATETIME NOT NULL,
 recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, revision INT NOT NULL DEFAULT 0, pending BOOLEAN NOT NULL DEFAULT FALSE,
 issue VARCHAR(200),
 UNIQUE KEY(site_id,id), KEY(site_id,stay_id,happened_at),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id), FOREIGN KEY(site_id,author_id) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS care_change (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, record_id BIGINT NOT NULL, editor_id BIGINT NOT NULL,
 kind VARCHAR(40) NOT NULL, summary VARCHAR(500) NOT NULL, internal_note VARCHAR(500) NOT NULL,
 happened_at DATETIME NOT NULL, issue VARCHAR(200), reason VARCHAR(200) NOT NULL, changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(site_id,record_id) REFERENCES care_record(site_id,id), FOREIGN KEY(site_id,editor_id) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS audit (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, actor_id BIGINT NOT NULL, action VARCHAR(40) NOT NULL,
 detail VARCHAR(240) NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, KEY(site_id,id),
 FOREIGN KEY(site_id,actor_id) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

-- 0.3.0。账号、经核验的关系和当次授权分别管理。旧 stay.shared 仅供升级读取。
CREATE TABLE IF NOT EXISTS account_invitation (
 site_id BIGINT NOT NULL, account_id BIGINT NOT NULL, digest CHAR(64) NOT NULL,
 expires_at DATETIME NOT NULL, issued_by BIGINT NOT NULL, PRIMARY KEY(site_id,account_id),
 FOREIGN KEY(site_id,account_id) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,issued_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS staff_assignment (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, account_id BIGINT NOT NULL,
 role VARCHAR(12) NOT NULL, supervisor BOOLEAN NOT NULL, assigned_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 ended_at DATETIME, assigned_by BIGINT,
 current_staff BIGINT GENERATED ALWAYS AS (IF(ended_at IS NULL,account_id,NULL)) STORED,
 UNIQUE KEY(site_id,current_staff), FOREIGN KEY(site_id,account_id) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,assigned_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS family_relationship (
 site_id BIGINT NOT NULL, account_id BIGINT NOT NULL, person_id BIGINT NOT NULL,
 kinship VARCHAR(16) NOT NULL, verified_by BIGINT, verified_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 active BOOLEAN NOT NULL DEFAULT TRUE, PRIMARY KEY(site_id,person_id,account_id),
 FOREIGN KEY(site_id,account_id) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,person_id) REFERENCES person(site_id,id),
 FOREIGN KEY(site_id,verified_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS stay_authorization (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL, account_id BIGINT NOT NULL,
 scope VARCHAR(12) NOT NULL CHECK (scope IN ('PROFILE','CARE')), basis VARCHAR(32) NOT NULL,
 granted_by BIGINT, granted_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 revoked_by BIGINT, revoked_at DATETIME, end_reason VARCHAR(32),
 recipient BIGINT GENERATED ALWAYS AS (IF(revoked_at IS NULL,account_id,NULL)) STORED,
 UNIQUE KEY(site_id,stay_id,recipient), KEY(site_id,account_id,revoked_at),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id),
 FOREIGN KEY(site_id,account_id) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,granted_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,revoked_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS app_migration (
 code VARCHAR(48) PRIMARY KEY, applied_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;
