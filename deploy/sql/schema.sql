-- ============================================================
-- 思维锻造 MindForge —— 数据库 Schema（技术方案 §17）
-- M1 后端用内存替身，本 DDL 供「切换到 MySQL」时初始化。
-- 公共字段：id / create_time / update_time / deleted / version
-- ============================================================
SET NAMES utf8mb4;

-- ============ 用户 / 鉴权 / 实验分组 ============
CREATE TABLE IF NOT EXISTS mf_user (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  nickname      VARCHAR(64),
  avatar        VARCHAR(255),
  phone         VARCHAR(32),
  source        VARCHAR(32),                       -- wechat_mp / web
  sys_role      VARCHAR(16)  DEFAULT 'user',       -- user / admin（RBAC）
  experiment_group VARCHAR(16) DEFAULT 'TRAIN',    -- TRAIN / HOLDOUT (§11.2)
  scaffold_default VARCHAR(8)  DEFAULT 'L1',
  status        VARCHAR(16)  DEFAULT 'active',
  create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      DEFAULT 0,
  version       INT          DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_user_oauth (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id     BIGINT NOT NULL,
  platform    VARCHAR(16),                         -- wechat_mp / web
  open_id     VARCHAR(64),
  union_id    VARCHAR(64),
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_platform_openid (platform, open_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 字典 ============
CREATE TABLE IF NOT EXISTS mf_scenario (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) UNIQUE, name VARCHAR(64), icon VARCHAR(16), intro VARCHAR(255),
  guide_questions_json JSON, sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_persona (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) UNIQUE, name VARCHAR(64), icon VARCHAR(16), title VARCHAR(64),
  focus_dims_json JSON, prompt_template_id VARCHAR(64), sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_framework (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(32) UNIQUE, name VARCHAR(64), type VARCHAR(16),   -- depth / structure
  intro VARCHAR(255), prompt_template_id VARCHAR(64), sort INT DEFAULT 0, enabled TINYINT DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 固化脚本库（分支 A, §6.1）============
CREATE TABLE IF NOT EXISTS mf_probe_script (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  script_code VARCHAR(32), framework_code VARCHAR(32), version VARCHAR(16),
  steps_json JSON, status VARCHAR(16) DEFAULT 'draft',          -- draft/reviewing/online
  ab_group VARCHAR(16), enabled TINYINT DEFAULT 1,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_probe_run (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, script_code VARCHAR(32), script_version VARCHAR(16),
  cur_step INT, step_retry INT, hint_level TINYINT,
  answers_json JSON, dim_scores_json JSON, status VARCHAR(16),
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 训练会话（5 步状态机）============
CREATE TABLE IF NOT EXISTS mf_session (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT,
  mode VARCHAR(16),                 -- scenario/role_view/ppt/insight/baseline/retest
  session_mode VARCHAR(16),         -- TRAIN/FIRESCUE
  probe_branch VARCHAR(16),         -- SCRIPT/AI/SCRIPT_THEN_AI
  scenario_code VARCHAR(32), framework_code VARCHAR(32), topic VARCHAR(255),
  step VARCHAR(16),                 -- SCENARIO/DUMP/PROBING/STRUCTURE/REVERSE; 非 scenario 为 NULL
  reverse_skipped TINYINT DEFAULT 0,
  status VARCHAR(16) DEFAULT 'active',
  scaffold_level VARCHAR(8) DEFAULT 'L1',
  raw_dump TEXT, depth_total INT DEFAULT 0, depth_tier VARCHAR(16),
  turn_count INT DEFAULT 0, token_used BIGINT DEFAULT 0,
  start_time DATETIME DEFAULT CURRENT_TIMESTAMP, end_time DATETIME,
  KEY idx_user_start (user_id, start_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_message (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, step VARCHAR(16), branch VARCHAR(8),       -- SCRIPT/AI
  role VARCHAR(8), content TEXT,                                -- user/ai/system
  depth_total INT, depth_delta INT, dims_json JSON,
  hint_triggered TINYINT, token_in INT, token_out INT,
  audit_status VARCHAR(16), seq INT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_session_seq (session_id, seq)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_structure (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, pyramid_json JSON, lead_conclusion_ratio DECIMAL(4,2),
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 角色视角 / PPT ============
CREATE TABLE IF NOT EXISTS mf_role_analysis (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, persona_code VARCHAR(32), question VARCHAR(255),
  user_guess_json JSON, reveal_dims_json JSON,
  hit_count INT, miss_count INT, hit_ratio DECIMAL(4,2), analysis_json JSON,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_ppt_outline (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, scenario_code VARCHAR(32), slides_json JSON,
  lead_conclusion_ratio DECIMAL(4,2), evidence_count INT, fact_ratio DECIMAL(4,2),
  export_format VARCHAR(16), create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 穿透报告 / 成长 / 前后测 ============
CREATE TABLE IF NOT EXISTS mf_insight (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT, core_analysis TEXT, key_findings TEXT, conclusion TEXT,
  recommendations TEXT, create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_growth_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT, session_id BIGINT, scenario_code VARCHAR(32), total_score INT,
  radar_json JSON, penetration_branch VARCHAR(16),              -- SCRIPT/AI/MIXED
  is_micro TINYINT DEFAULT 0, is_firescue TINYINT DEFAULT 0,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_time (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_assessment (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT, type VARCHAR(16),                             -- baseline/retest
  topic VARCHAR(255), artifact TEXT, depth_json JSON, structure_json JSON,
  scaffold_assigned VARCHAR(8), create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_type (user_id, type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_transfer (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT, session_id BIGINT, feedback_text TEXT, artifact TEXT,
  transfer_score INT, reward_points INT, recall_time DATETIME,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============ 配额 / 埋点 / 审核 ============
CREATE TABLE IF NOT EXISTS mf_quota (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT, quota_type VARCHAR(32), used INT, limit_ INT, reset_time DATETIME
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_event (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT, session_id BIGINT, event_type VARCHAR(64), props_json JSON,
  create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_stat_daily (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  stat_date DATE, sessions_train INT, sessions_firescue INT,
  micro_convert_rate DECIMAL(5,4), steps_json JSON, ppts INT, insights INT, active INT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS mf_audit_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  biz_type VARCHAR(32), biz_id BIGINT, content_hash VARCHAR(64),
  result VARCHAR(16), risk_label VARCHAR(64), create_time DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
