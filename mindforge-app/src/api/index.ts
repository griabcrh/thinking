import { request } from './request';

// ============================================================
// 类型定义（严格对齐 mindforge-server 各 Service 返回体 / model）
// ============================================================

// ---- 字典（§18 DictController） ----
export interface Scenario {
  code: string;
  name: string;
  icon: string;
  intro: string;
  guideQuestions: string[];
}
export interface Persona {
  code: string;
  name: string;
  icon: string;
  title: string;
  focusDims: string[];
}
export interface Framework {
  code: string;
  name: string;
  /** depth | structure */
  type: string;
  intro: string;
}

// ---- 认证（AuthService.LoginResult） ----
export interface LoginResult {
  token: string;
  userId: string;
  nickname: string;
  experimentGroup: string;
}

// ---- 会话（train.model.Session） ----
export type SessionStep = 'DUMP' | 'PROBING' | 'STRUCTURE' | 'REVERSE' | null;
export interface Session {
  id: string;
  userId: string;
  /** scenario / role_view / ppt / insight */
  mode: string;
  sessionMode: 'TRAIN' | 'FIRESCUE';
  probeBranch: 'SCRIPT' | 'AI' | 'SCRIPT_THEN_AI' | null;
  scenarioCode: string | null;
  frameworkCode: string | null;
  topic: string | null;
  step: SessionStep;
  reverseSkipped: boolean;
  status: 'active' | 'closed';
  scaffoldLevel: 'L1' | 'L2' | 'L3';
  experimentGroup: string;
  rawDump: string | null;
  depthTotal: number;
  depthTier: string | null;
  turnCount: number;
  aiRounds: number;
  hintTriggers: number;
  probePointClosed: boolean;
  structureDone: boolean;
  userLeadConclusionRatio: number;
  aiLeadConclusionRatio: number;
  personaCode: string | null;
  roleQuestion: string | null;
  roleGuess: string[] | null;
  startTime: string;
  endTime: string | null;
}

// ---- 评分（scoring.model） ----
export interface DimScore {
  key: string; // D1..D5
  score: number; // 0/2/4
  evidence: string;
  tip: string;
}
export interface DepthScore {
  total: number;
  /** 枚举名 SURFACE / ONWAY / THROUGH */
  tier: string;
  delta: number;
  dims: DimScore[];
  oneLine: string;
}
export interface StructureScore {
  leadConclusionRatio: number;
  evidenceCount: number;
  factRatio: number;
}

// ---- ③ 分支 / 固化步 ----
export interface ProbeBranchResult {
  branch: string;
  /** 固化分支首题；AI 分支为 null */
  firstPrompt: string | null;
  totalSteps: number;
  scriptCode: string | null;
}
export interface StepOutcome {
  action: 'ADVANCE' | 'RETRY' | 'DOWNGRADE' | 'FALLBACK_PASS' | 'DONE';
  passed: boolean;
  fallback: boolean;
  curStep: number;
  totalSteps: number;
  nextPrompt: string | null;
  hintLevel: number;
  dimScore: number;
  depthScore: DepthScore | null;
  note: string;
}

// ---- ④ 用户产出 ----
export interface UserStructureResult {
  score: StructureScore;
  comment: string;
  critiques: string[];
  outline: any;
}

// ---- 救火微训练 ----
export interface MicroResult {
  passed: boolean;
  score: DepthScore;
  note: string;
}

// ---- 归档（SessionService.CloseResult） ----
export interface Radar {
  leadConclusionUser: number;
  leadConclusionAi: number;
  evidenceSufficiency: number;
  penetration: number;
  independence: number;
  roleViewVision: number;
}
export interface ScaffoldAdjustment {
  before: string;
  after: string;
  changed: boolean;
  unlockHint: string;
}
export interface CloseResult {
  session: Session;
  radar: Radar | null;
  scaffoldAdjustment: ScaffoldAdjustment | null;
}

// ---- 角色视角（RoleViewService.RevealResult，包在 StreamFlows 的 reveal 事件 data 内） ----
export interface RevealResult {
  personaCode: string;
  question: string;
  revealDims: string[];
  hits: string[];
  misses: string[];
  hitRatio: number;
  analysis: string;
}

// ---- PPT（PptService.Outline） ----
export interface Slide {
  title: string;
  points: string[];
  note: string;
  rewritten: boolean;
}
export interface PptOutline {
  id: string;
  sessionId: string | null;
  scenarioCode: string;
  slides: Slide[];
  leadConclusionRatio: number;
  evidenceCount: number;
  factRatio: number;
}

// ---- 成长 / 迁移 / 配额 ----
export interface GrowthSummary {
  trainCount: number;
  microCount: number;
  avgScore: number;
  radar: Radar;
}
export interface GrowthRecord {
  userId: string;
  sessionId: string;
  scenarioCode: string;
  totalScore: number;
  radar: Radar;
  penetrationBranch: string;
  micro: boolean;
  firescue: boolean;
  createTime: string;
}
export interface TransferRecord {
  userId: string;
  sessionId: string;
  feedback: string;
  artifactScore: number | null;
  transferScore: number | null;
  rewardPoints: number;
  createTime: string;
}
export interface QuotaUsage {
  used: number;
  limit: number;
}
export interface QuotaSnapshot {
  probeDaily: QuotaUsage;
  insightDaily: QuotaUsage;
  pptDaily: QuotaUsage;
  resetTime: string;
}
export interface ScaffoldInfo {
  scenarioCode: string;
  level: string;
  label?: string;
  desc?: string;
}

// ---- 前后测 ----
export interface Assessment {
  userId: string;
  type: string;
  topic: string;
  artifact: string;
  depth: DepthScore;
  structure: StructureScore;
  createTime: string;
}
export interface BaselineResult {
  assessment: Assessment;
  scaffoldAssigned: string;
  note: string;
}
export interface RetestResult {
  baseline: Assessment;
  retest: Assessment;
  diff: Record<string, number>;
}
export interface RetestEligibility {
  eligible: boolean;
  reason?: string;
  weeksSinceBaseline?: number;
  trainSessions?: number;
  needWeeks?: number;
  needSessions?: number;
}

// ============================================================
// 字典
// ============================================================
export const getScenarios = () => request<Scenario[]>('/api/scenarios');
export const getPersonas = () => request<Persona[]>('/api/personas');
export const getFrameworks = () => request<Framework[]>('/api/frameworks');

// ============================================================
// 认证（§18 AuthController）
// ============================================================
export const wxLogin = (code: string) =>
  request<LoginResult>('/api/auth/wx-login', { method: 'POST', data: { code } });
export const webLogin = (account: string) =>
  request<LoginResult>('/api/auth/login', { method: 'POST', data: { account } });

// ============================================================
// 会话 5 步（SessionController）
// ============================================================
export interface CreateSessionReq {
  mode?: 'scenario' | 'role_view' | 'ppt' | 'insight';
  scenarioCode?: string;
  frameworkCode?: string;
  sessionMode?: 'TRAIN' | 'FIRESCUE';
  personaCode?: string;
  question?: string;
  topic?: string;
}
export const createSession = (req: CreateSessionReq) =>
  request<Session>('/api/sessions', { method: 'POST', data: req });
/** 便捷：场景训练会话。 */
export const createScenarioSession = (
  scenarioCode: string,
  frameworkCode: string,
  sessionMode: 'TRAIN' | 'FIRESCUE' = 'TRAIN'
) => createSession({ mode: 'scenario', scenarioCode, frameworkCode, sessionMode });

export const getSession = (id: string) => request<Session>(`/api/sessions/${id}`);
export const mySessions = () => request<Session[]>('/api/sessions/me');

// ② 倒出想法
export const saveDump = (id: string, rawDump: string) =>
  request<Session>(`/api/sessions/${id}/dump`, { method: 'POST', data: { rawDump } });

// ③ 分支
export const chooseBranch = (id: string, branch: string) =>
  request<ProbeBranchResult>(`/api/sessions/${id}/probe/branch`, {
    method: 'PUT',
    data: { branch },
  });
// ③-A 固化步（非流式）
export const submitScriptStep = (id: string, answer: string) =>
  request<StepOutcome>(`/api/sessions/${id}/probe/script/step`, {
    method: 'POST',
    data: { answer },
  });
// ③-B AI 追问走 SSE（见 useStream：POST /api/sessions/{id}/probe/ai）
// ③ 用户主动收束追问点
export const closeProbe = (id: string) =>
  request<Session>(`/api/sessions/${id}/probe/close`, { method: 'POST' });

// ④ 结构化走 SSE（POST /api/sessions/{id}/structure）
// ④ 用户产出提交（升档 gate 唯一口径）
export const submitUserStructure = (id: string, content: string) =>
  request<UserStructureResult>(`/api/sessions/${id}/structure/user`, {
    method: 'POST',
    data: { content },
  });

// ⑤ 反向训练走 SSE（POST /api/sessions/{id}/reverse）

// 救火 → 微训练
export const getMicroQuestions = (id: string) =>
  request<string[]>(`/api/sessions/${id}/firescue/micro`);
export const submitMicro = (id: string, answer: string) =>
  request<MicroResult>(`/api/sessions/${id}/firescue/micro`, {
    method: 'POST',
    data: { answer },
  });

// 穿透分析走 SSE（POST /api/sessions/{id}/insight）

// 步骤流转 / 重新开始
export const stepTransition = (id: string, step: string) =>
  request<Session>(`/api/sessions/${id}/step`, { method: 'PUT', data: { step } });

// 归档（→ CloseResult：雷达 + 调档）
export const archiveSession = (id: string) =>
  request<CloseResult>(`/api/sessions/${id}/archive`, { method: 'POST' });

// ============================================================
// 角色视角（RoleViewController，绑定 session）
// ============================================================
export const saveRoleGuess = (id: string, guess: string[]) =>
  request<Session>(`/api/sessions/${id}/role-view/guess`, { method: 'POST', data: { guess } });
// 揭晓走 SSE（POST /api/sessions/{id}/role-view/reveal）

// ============================================================
// PPT（PptController，绑定 session）
// ============================================================
// 生成走 SSE（POST /api/sessions/{id}/ppt/outline）
export const getPpt = (id: string) => request<PptOutline>(`/api/ppt/${id}`);
export const exportPpt = (id: string, format = 'markdown') =>
  request<string>(`/api/ppt/${id}/export`, { method: 'GET', data: { format } });

// ============================================================
// 成长 / 迁移 / 配额 / 档位（GrowthController）
// ============================================================
export const getGrowth = () => request<GrowthSummary>('/api/me/growth');
export const getGrowthHistory = () => request<GrowthRecord[]>('/api/me/growth/history');
export const getTransfers = () => request<TransferRecord[]>('/api/me/transfer');
export const getQuota = () => request<QuotaSnapshot>('/api/me/quota');
export const getScaffold = (scenarioCode: string) =>
  request<ScaffoldInfo>('/api/me/scaffold', { method: 'GET', data: { scenarioCode } });
export const setScaffold = (scenarioCode: string, level: string) =>
  request<ScaffoldInfo>('/api/me/scaffold', { method: 'PUT', data: { scenarioCode, level } });

// ============================================================
// 前后测 / 迁移（AssessmentController）
// ============================================================
export const baseline = (topic: string, artifact: string) =>
  request<BaselineResult>('/api/assessment/baseline', {
    method: 'POST',
    data: { topic, artifact },
  });
export const retestEligibility = () =>
  request<RetestEligibility>('/api/assessment/retest/eligibility');
export const retest = (topic: string, artifact: string) =>
  request<RetestResult>('/api/assessment/retest', { method: 'POST', data: { topic, artifact } });
export const submitTransfer = (sessionId: string, feedback: string, artifact?: string) =>
  request<TransferRecord>('/api/transfer', {
    method: 'POST',
    data: { sessionId, feedback, artifact },
  });

// ============================================================
// 运营后台（AdminController，只读）
// ============================================================
export const getAdminStats = () => request<Record<string, any>>('/api/admin/stats');

// ---- 辅助：档位标尺 → 中文标签（depthScore.tier 为枚举名） ----
export function tierLabel(tier: string | null | undefined): string {
  switch (tier) {
    case 'THROUGH':
    case '穿透':
      return '穿透';
    case 'ONWAY':
    case '在路上':
      return '在路上';
    case 'SURFACE':
    case '表面':
      return '表面';
    default:
      return tier || '';
  }
}
