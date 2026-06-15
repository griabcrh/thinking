-- ============================================================
-- 思维锻造 MindForge —— 启动建表 DDL（真实 MySQL 持久化）
-- 由 spring.sql.init 在应用启动时执行（幂等 CREATE TABLE IF NOT EXISTS）。
-- 说明：id 列统一 VARCHAR（沿用应用生成的字符串 ID，如 u1/s1002/p1），
-- 与现有代码契合，避免改为 BIGINT 自增带来的全代码 ripple；仍为真实落库。
-- 字典/脚本由 DataSeeder 在建表后 seed（首启写入，已存在则跳过）。
-- ============================================================

-- ============ 用户 ============
CREATE TABLE IF NOT EXISTS mf_user (
  id            VARCHAR(32) PRIMARY KEY,
  external_key  VARCHAR(128) UNIQUE,                 -- 登录映射键：wx:{code}/web:{account}/id:{x}
  nickname      VARCHAR(64),
  avatar        VARCHAR(255),
  phone         VARCHAR(32),
  source        VARCHAR(32),
  sys_role      VARCHAR(16)  DEFAULT 'user',
  experiment_group VARCHAR(16) DEFAULT 'TRAIN',
  scaffold_default VARCHAR(8)  DEFAULT 'L1',
  status        VARCHAR(16)  DEFAULT 'active',
  create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 训练会话（5 步状态机 + 服务端运行态）============
CREATE TABLE IF NOT EXISTS mf_session (
  id            VARCHAR(32) PRIMARY KEY,
  user_id       VARCHAR(32),
  mode          VARCHAR(16),
  session_mode  VARCHAR(16),
  probe_branch  VARCHAR(16),
  experiment_group VARCHAR(16) DEFAULT 'TRAIN',
  scenario_code VARCHAR(32),
  framework_code VARCHAR(32),
  topic         VARCHAR(255),
  step          VARCHAR(16),
  reverse_skipped TINYINT DEFAULT 0,
  status        VARCHAR(16) DEFAULT 'active',
  scaffold_level VARCHAR(8) DEFAULT 'L1',
  raw_dump      TEXT,
  depth_total   INT DEFAULT 0,
  depth_tier    VARCHAR(16),
  turn_count    INT DEFAULT 0,
  token_used    BIGINT DEFAULT 0,
  -- ③ 分支 B 运行态
  ai_rounds         INT DEFAULT 0,
  eff_rounds        INT DEFAULT 0,
  no_progress_streak INT DEFAULT 0,
  max_depth_total   INT DEFAULT 0,
  hint_triggers     INT DEFAULT 0,
  probe_point_closed TINYINT DEFAULT 0,
  -- ④ 结构化产物分（user/ai 两条口径）
  ai_lead_conclusion_ratio   DOUBLE DEFAULT 0,
  ai_fact_ratio              DOUBLE DEFAULT 0,
  ai_evidence_count          INT DEFAULT 0,
  user_lead_conclusion_ratio DOUBLE DEFAULT -1,
  user_fact_ratio            DOUBLE DEFAULT 0,
  user_evidence_count        INT DEFAULT 0,
  structure_done    TINYINT DEFAULT 0,
  -- 救火→微训练 / 角色视角 / 归档标记
  micro_pass_count  INT DEFAULT 0,
  persona_code      VARCHAR(32),
  role_question     VARCHAR(255),
  growth_recorded   TINYINT DEFAULT 0,
  -- 嵌套运行态（JSON）
  probe_run_json    JSON,
  micro_questions_json JSON,
  role_guess_json   JSON,
  start_time    DATETIME DEFAULT CURRENT_TIMESTAMP,
  end_time      DATETIME,
  KEY idx_user_start (user_id, start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 成长记录 / 换位视野度 ============
CREATE TABLE IF NOT EXISTS mf_growth_record (
  id            VARCHAR(32) PRIMARY KEY,
  user_id       VARCHAR(32),
  session_id    VARCHAR(32),
  scenario_code VARCHAR(32),
  total_score   INT,
  radar_json    JSON,
  penetration_branch VARCHAR(16),
  is_micro      TINYINT DEFAULT 0,
  is_firescue   TINYINT DEFAULT 0,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_time (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_role_vision (
  user_id     VARCHAR(32) PRIMARY KEY,
  hit_ratio   DOUBLE DEFAULT 0,
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 前后测 ============
CREATE TABLE IF NOT EXISTS mf_assessment (
  id            VARCHAR(32) PRIMARY KEY,
  user_id       VARCHAR(32),
  type          VARCHAR(16),                         -- baseline / retest
  topic         VARCHAR(255),
  artifact      TEXT,
  depth_total   INT,
  lead_conclusion_ratio DECIMAL(5,3),
  fact_ratio    DECIMAL(5,3),
  evidence_count INT,
  depth_json    JSON,                                 -- 完整快照（只写，供审计）
  structure_json JSON,
  scaffold_assigned VARCHAR(8),
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_type (user_id, type, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 迁移分 ============
CREATE TABLE IF NOT EXISTS mf_transfer (
  id            VARCHAR(32) PRIMARY KEY,
  user_id       VARCHAR(32),
  session_id    VARCHAR(32),
  feedback_text TEXT,
  artifact      TEXT,
  artifact_score INT,
  transfer_score DECIMAL(6,1),
  reward_points INT,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_time (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 脚手架档位运行态（用户 × 场景；'*' 为全局初始档）============
CREATE TABLE IF NOT EXISTS mf_scaffold_state (
  user_id       VARCHAR(32),
  scenario_code VARCHAR(40),                         -- 业务场景 code，或 '*' 表全局初始档
  level         VARCHAR(8) DEFAULT 'L1',
  consecutive_qualified INT DEFAULT 0,
  consecutive_struggle  INT DEFAULT 0,
  update_time   DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, scenario_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ PPT 大纲 ============
CREATE TABLE IF NOT EXISTS mf_ppt_outline (
  id            VARCHAR(32) PRIMARY KEY,
  session_id    VARCHAR(32),
  scenario_code VARCHAR(32),
  slides_json   JSON,
  lead_conclusion_ratio DECIMAL(4,2),
  evidence_count INT,
  fact_ratio    DECIMAL(4,2),
  export_format VARCHAR(16),
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 配额（按天计数；预扣 + 失败回补，单一真相源）============
CREATE TABLE IF NOT EXISTS mf_quota (
  user_id     VARCHAR(32),
  quota_type  VARCHAR(32),
  period      VARCHAR(16),                            -- yyyy-MM-dd
  used        INT DEFAULT 0,
  limit_      INT,
  update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, quota_type, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 埋点事件 ============
CREATE TABLE IF NOT EXISTS mf_event (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id     VARCHAR(32),
  session_id  VARCHAR(32),
  event_type  VARCHAR(64),
  props_json  JSON,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_type (event_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 字典 / 固化脚本（由 DataSeeder 首启 seed）============
CREATE TABLE IF NOT EXISTS mf_scenario (
  code VARCHAR(32) PRIMARY KEY,
  name VARCHAR(64), icon VARCHAR(16), intro VARCHAR(255),
  guide_questions_json JSON, sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_persona (
  code VARCHAR(32) PRIMARY KEY,
  name VARCHAR(64), icon VARCHAR(16), title VARCHAR(64),
  focus_dims_json JSON, sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_framework (
  code VARCHAR(32) PRIMARY KEY,
  name VARCHAR(64), type VARCHAR(16), intro VARCHAR(255),
  sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_probe_script (
  script_code   VARCHAR(32) PRIMARY KEY,
  framework_code VARCHAR(32),
  version       VARCHAR(16),
  steps_json    JSON,
  status        VARCHAR(16) DEFAULT 'online',
  enabled       TINYINT DEFAULT 1,
  create_time   DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_framework (framework_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
