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
 issue VARCHAR(200), request_id CHAR(36) CHARACTER SET ascii, request_fingerprint CHAR(64) CHARACTER SET ascii,
 UNIQUE KEY uq_care_request(site_id,author_id,request_id),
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
 access_version BIGINT NOT NULL DEFAULT 0,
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

-- 每院每餐只发布一次，避免改动菜谱后已订的 A、B 套餐含义改变。
CREATE TABLE IF NOT EXISTS meal_menu (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, meal_date DATE NOT NULL,
 slot VARCHAR(12) NOT NULL CHECK(slot IN ('BREAKFAST','LUNCH','DINNER')),
 first_dish VARCHAR(80) NOT NULL, second_dish VARCHAR(80) NOT NULL,
 published_by BIGINT NULL, published_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY(site_id,id), UNIQUE KEY(site_id,meal_date,slot),
 FOREIGN KEY(site_id,published_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

-- 订餐属于一次入住。取消后释放选择，操作轨迹保存在 audit，退住保留原单。
CREATE TABLE IF NOT EXISTS meal_order (
 site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL, menu_id BIGINT NOT NULL,
 choice VARCHAR(8) NOT NULL CHECK(choice IN ('FIRST','SECOND')),
 updated_by BIGINT NOT NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(site_id,stay_id,menu_id), KEY(site_id,menu_id,choice),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id),
 FOREIGN KEY(site_id,menu_id) REFERENCES meal_menu(site_id,id),
 FOREIGN KEY(site_id,updated_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

-- 喜好按本次入住保存。清空内容仍保留版本，防止旧页面覆盖新选择。
CREATE TABLE IF NOT EXISTS stay_preference (
 site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL,
 favorites VARCHAR(160) NOT NULL, avoidances VARCHAR(160) NOT NULL,
 interests VARCHAR(160) NOT NULL, habits VARCHAR(160) NOT NULL,
 revision INT NOT NULL CHECK(revision>0),
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(site_id,stay_id),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id)
) ENGINE=InnoDB;

-- 一次入住可多次外出，但待审、已批或离院中合计最多一条。外出不改变床位占用。
CREATE TABLE IF NOT EXISTS outing (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL,
 reason VARCHAR(120) NOT NULL, companion VARCHAR(40) NOT NULL,
 planned_at DATETIME NOT NULL, expected_at DATETIME NOT NULL, note VARCHAR(200),
 state VARCHAR(12) NOT NULL DEFAULT 'PENDING',
 requested_by BIGINT NOT NULL, requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 reviewed_by BIGINT, reviewed_at DATETIME, cancelled_by BIGINT, cancelled_at DATETIME,
 left_by BIGINT, left_at DATETIME, returned_by BIGINT, returned_at DATETIME,
 open_stay BIGINT GENERATED ALWAYS AS (IF(state IN ('PENDING','APPROVED','AWAY'),stay_id,NULL)) STORED,
 UNIQUE KEY(site_id,open_stay), KEY(site_id,stay_id,id),
 CHECK (state IN ('PENDING','APPROVED','REJECTED','AWAY','RETURNED','CANCELLED')),
 CHECK (expected_at > planned_at),
 CHECK ((state IN ('AWAY','RETURNED')) = (left_at IS NOT NULL)),
 CHECK ((state='RETURNED') = (returned_at IS NOT NULL)),
 CHECK (returned_at IS NULL OR returned_at >= left_at),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id),
 FOREIGN KEY(site_id,requested_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,reviewed_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,cancelled_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,left_by) REFERENCES account(site_id,id),
 FOREIGN KEY(site_id,returned_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;

-- 本人确认一次只追加一个模拟服务期。previous_id 为提交前的末期编号，首期用 0。
CREATE TABLE IF NOT EXISTS care_plan_period (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, site_id BIGINT NOT NULL, stay_id BIGINT NOT NULL,
 ordered_by BIGINT NOT NULL, request_id CHAR(36) NOT NULL, previous_id BIGINT NOT NULL,
 action VARCHAR(8) NOT NULL CHECK(action IN ('START','RENEW','SWITCH')),
 code VARCHAR(24) NOT NULL, plan_name VARCHAR(40) NOT NULL,
 price_fen INT NOT NULL CHECK(price_fen > 0), start_on DATE NOT NULL, end_on DATE NOT NULL,
 created_at DATETIME NOT NULL, CHECK(previous_id >= 0), CHECK(end_on >= start_on),
 UNIQUE KEY(site_id,ordered_by,request_id), UNIQUE KEY(site_id,stay_id,previous_id),
 UNIQUE KEY(site_id,stay_id,start_on), KEY(site_id,stay_id,id),
 FOREIGN KEY(site_id,stay_id) REFERENCES stay(site_id,id),
 FOREIGN KEY(site_id,ordered_by) REFERENCES account(site_id,id)
) ENGINE=InnoDB;
