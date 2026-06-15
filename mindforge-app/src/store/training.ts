import { defineStore } from 'pinia';
import * as api from '@/api';

/**
 * 训练会话状态（§22）：持有会话 + ③分支运行态 + 实时深度分，串起 5 步闭环。
 * 流式产物（结构化 data / 反向文本）由页面持有，避免重复持久化大文本。
 */
export const useTrainingStore = defineStore('training', {
  state: () => ({
    session: null as api.Session | null,
    branch: '' as string, // SCRIPT / AI / SCRIPT_THEN_AI
    scriptPrompt: '' as string,
    totalSteps: 0,
    curStep: 1,
    scriptDone: false,
    depth: null as api.DepthScore | null,
  }),
  getters: {
    step: (s) => s.session?.step ?? null,
    scaffoldLevel: (s) => s.session?.scaffoldLevel ?? 'L1',
    isFirescue: (s) => s.session?.sessionMode === 'FIRESCUE',
  },
  actions: {
    async start(scenarioCode: string, frameworkCode: string, mode: 'TRAIN' | 'FIRESCUE' = 'TRAIN') {
      this.session = await api.createScenarioSession(scenarioCode, frameworkCode, mode);
      this.reset();
      return this.session;
    },
    reset() {
      this.branch = '';
      this.scriptPrompt = '';
      this.totalSteps = 0;
      this.curStep = 1;
      this.scriptDone = false;
      this.depth = null;
    },
    async refresh() {
      if (this.session) this.session = await api.getSession(this.session.id);
    },
    async dump(text: string) {
      if (!this.session) return;
      this.session = await api.saveDump(this.session.id, text);
    },
    async pickBranch(branch: string) {
      if (!this.session) return;
      const r = await api.chooseBranch(this.session.id, branch);
      this.branch = r.branch;
      this.scriptPrompt = r.firstPrompt || '';
      this.totalSteps = r.totalSteps;
      this.curStep = 1;
      // SCRIPT_THEN_AI（固化走完转 AI 补盲点）不重置 scriptDone。
      if (branch === 'SCRIPT') this.scriptDone = false;
    },
    async submitScript(answer: string): Promise<api.StepOutcome | null> {
      if (!this.session) return null;
      const out = await api.submitScriptStep(this.session.id, answer);
      this.scriptPrompt = out.nextPrompt || this.scriptPrompt;
      this.curStep = out.curStep;
      if (out.depthScore) this.depth = out.depthScore;
      if (out.action === 'DONE') this.scriptDone = true;
      return out;
    },
    /** AI/固化追问后实时深度分（来自 score 事件或 StepOutcome）。 */
    setDepth(d: api.DepthScore) {
      this.depth = d;
    },
    async closeProbe() {
      if (!this.session) return;
      this.session = await api.closeProbe(this.session.id);
    },
  },
});
