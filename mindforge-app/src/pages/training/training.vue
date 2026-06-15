<script setup lang="ts">
import { onMounted, ref, computed } from 'vue';
import { useTrainingStore } from '@/store/training';
import * as api from '@/api';
import { useStream } from '@/api/useStream';
import StepBar from '@/components/StepBar.vue';
import BranchPicker from '@/components/BranchPicker.vue';
import DepthMeter from '@/components/DepthMeter.vue';
import ScaffoldBadge from '@/components/ScaffoldBadge.vue';

const store = useTrainingStore();
const scenarios = ref<api.Scenario[]>([]);
const frameworks = ref<api.Framework[]>([]);
const pickedScenario = ref('');
const pickedFramework = ref('first_principle');
const sessionMode = ref<'TRAIN' | 'FIRESCUE'>('TRAIN');

const dumpText = ref('');
const answer = ref('');
const lastOutcome = ref<api.StepOutcome | null>(null);
const aiStream = ref('');
const aiClosed = ref(false);
const closeSummary = ref('');

// ④ 结构化
const structureData = ref<any>(null); // { outline, score, scaffoldLevel, guidance }
const userContent = ref('');
const userResult = ref<api.UserStructureResult | null>(null);

// ⑤ 反向
const reverseText = ref('');
const reverseStreaming = ref(false);

// 救火微训练
const microQuestions = ref<string[]>([]);
const microAnswer = ref('');
const microResult = ref<api.MicroResult | null>(null);

// 归档结果
const closeResult = ref<api.CloseResult | null>(null);

const loading = ref(false);
const busy = ref(false);

const step = computed(() => store.step);
const depthFrameworks = computed(() => frameworks.value.filter((f) => f.type === 'depth'));
const level = computed(() => store.scaffoldLevel);
// L1/救火：AI 已给完整产物，确认即可；L2/L3：需用户亲自提交产出（升档 gate）。
const needUserSubmit = computed(
  () => (level.value === 'L2' || level.value === 'L3') && !store.isFirescue
);
const structureDone = computed(() => store.session?.structureDone ?? false);

function genKey() {
  return 'k-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
}

onMounted(async () => {
  scenarios.value = await api.getScenarios();
  frameworks.value = await api.getFrameworks();
});

async function start() {
  if (!pickedScenario.value) return uni.showToast({ title: '请选择场景', icon: 'none' });
  loading.value = true;
  try {
    await store.start(pickedScenario.value, pickedFramework.value, sessionMode.value);
    resetTransient();
  } finally {
    loading.value = false;
  }
}

function resetTransient() {
  lastOutcome.value = null;
  aiStream.value = '';
  aiClosed.value = false;
  closeSummary.value = '';
  structureData.value = null;
  userContent.value = '';
  userResult.value = null;
  reverseText.value = '';
  microQuestions.value = [];
  microAnswer.value = '';
  microResult.value = null;
  closeResult.value = null;
}

async function submitDump() {
  if (!dumpText.value.trim()) return;
  await store.dump(dumpText.value.trim());
  // 救火模式停在 DUMP，可直接跳 ④ 结构化（服务端守卫放行）。
  if (store.isFirescue) toStructure();
}

async function pick(branch: string) {
  await store.pickBranch(branch);
}

async function submitScript() {
  if (!answer.value.trim()) return;
  busy.value = true;
  try {
    lastOutcome.value = await store.submitScript(answer.value.trim());
    answer.value = '';
  } finally {
    busy.value = false;
  }
}

function submitAi() {
  if (!store.session || !answer.value.trim()) return;
  aiStream.value = '';
  const a = answer.value.trim();
  answer.value = '';
  busy.value = true;
  useStream(
    `/api/sessions/${store.session.id}/probe/ai`,
    { payload: { answer: a }, idempotencyKey: genKey() },
    {
      onEvent: (e) => {
        if (e.event === 'token') aiStream.value += e.data;
        else if (e.event === 'score') store.setDepth(e.data);
        else if (e.event === 'done') {
          if (e.data?.closed) {
            aiClosed.value = true;
            closeSummary.value = e.data.summary || '';
          }
        }
      },
      onDone: async () => {
        busy.value = false;
        await store.refresh();
      },
      onError: () => {
        busy.value = false;
      },
    }
  );
}

// AI 分支「够了」：先服务端收束追问点，再进入结构化。
async function aiEnough() {
  if (!store.session) return;
  if (!aiClosed.value) {
    try {
      await store.closeProbe();
    } catch {
      /* 已收束 */
    }
  }
  toStructure();
}

// 固化走完后「再用 AI 追问补盲点」（§6.3 SCRIPT_THEN_AI）。
async function scriptThenAi() {
  await store.pickBranch('SCRIPT_THEN_AI');
  aiClosed.value = false;
  aiStream.value = '';
}

function toStructure() {
  if (!store.session) return;
  structureData.value = null;
  userResult.value = null;
  busy.value = true;
  useStream(
    `/api/sessions/${store.session.id}/structure`,
    { idempotencyKey: genKey() },
    {
      onEvent: (e) => {
        if (e.event === 'structure') structureData.value = e.data;
      },
      onDone: async () => {
        busy.value = false;
        await store.refresh();
        if (store.isFirescue) loadMicro();
      },
      onError: () => {
        busy.value = false;
      },
    }
  );
}

async function submitUserStructure() {
  if (!store.session || !userContent.value.trim()) return;
  busy.value = true;
  try {
    userResult.value = await api.submitUserStructure(store.session.id, userContent.value.trim());
    await store.refresh();
  } finally {
    busy.value = false;
  }
}

function toReverse() {
  if (!store.session) return;
  reverseText.value = '';
  reverseStreaming.value = true;
  busy.value = true;
  useStream(
    `/api/sessions/${store.session.id}/reverse`,
    { idempotencyKey: genKey() },
    {
      onEvent: (e) => {
        if (e.event === 'token') reverseText.value += e.data;
      },
      onDone: async () => {
        busy.value = false;
        reverseStreaming.value = false;
        await store.refresh();
      },
      onError: () => {
        busy.value = false;
        reverseStreaming.value = false;
      },
    }
  );
}

// ---- 救火微训练（§12） ----
async function loadMicro() {
  if (!store.session) return;
  try {
    microQuestions.value = await api.getMicroQuestions(store.session.id);
  } catch {
    /* HOLDOUT 组无微训练 */
  }
}
async function submitMicro() {
  if (!store.session || !microAnswer.value.trim()) return;
  busy.value = true;
  try {
    microResult.value = await api.submitMicro(store.session.id, microAnswer.value.trim());
  } finally {
    busy.value = false;
  }
}

async function finish() {
  if (!store.session) return;
  busy.value = true;
  try {
    closeResult.value = await api.archiveSession(store.session.id);
    uni.showToast({ title: '已归档', icon: 'success' });
  } finally {
    busy.value = false;
  }
}

function restart() {
  store.$reset();
  resetTransient();
  pickedScenario.value = '';
}

function tierLabel(t: string | null | undefined) {
  return api.tierLabel(t);
}
// 兼容 outline 两种结构：金字塔 pyramid[] 或 PPT 风格 slides[]。
function groupsOf(outline: any): any[] {
  if (!outline) return [];
  return outline.pyramid || outline.slides || [];
}
function conclusionOf(g: any) {
  return g.conclusion ?? g.title ?? '';
}
</script>

<template>
  <view class="page">
    <StepBar :current="step" />
    <view v-if="store.session" class="topbar">
      <ScaffoldBadge :level="level" />
      <text class="turn">
        {{ store.isFirescue ? '🚒 救火' : '训练' }} · 第 {{ store.session.turnCount }} 轮
      </text>
    </view>

    <!-- ① 选择场景 + 框架 -->
    <view v-if="!store.session" class="card">
      <text class="h">① 选择场景</text>
      <view class="scenarios">
        <view
          v-for="s in scenarios"
          :key="s.code"
          class="scard"
          :class="{ on: pickedScenario === s.code }"
          @click="pickedScenario = s.code"
        >
          <text class="si">{{ s.icon }}</text>
          <text class="sn">{{ s.name }}</text>
        </view>
      </view>
      <text class="h2">选择思维框架（想透）</text>
      <view class="fw">
        <text
          v-for="f in depthFrameworks"
          :key="f.code"
          class="chip"
          :class="{ on: pickedFramework === f.code }"
          @click="pickedFramework = f.code"
          >{{ f.name }}</text
        >
      </view>
      <view class="modes">
        <text
          class="chip"
          :class="{ on: sessionMode === 'TRAIN' }"
          @click="sessionMode = 'TRAIN'"
          >🎯 训练模式</text
        >
        <text
          class="chip"
          :class="{ on: sessionMode === 'FIRESCUE' }"
          @click="sessionMode = 'FIRESCUE'"
          >🚒 救火模式（先出活）</text
        >
      </view>
      <button class="btn" :disabled="loading" @click="start">开始训练</button>
    </view>

    <!-- ② 倒出想法 -->
    <view v-else-if="step === 'DUMP'" class="card">
      <text class="h">② 倒出想法</text>
      <text class="tip">把脑子里关于这个议题的想法，一股脑倒出来，不用工整。</text>
      <textarea v-model="dumpText" class="ta" placeholder="例如：项目延期了，团队士气低落……" />
      <button class="btn" @click="submitDump">
        {{ store.isFirescue ? '直接出结构（救火）' : '下一步：引导拆解' }}
      </button>
    </view>

    <!-- ③ 引导拆解 -->
    <view v-else-if="step === 'PROBING'" class="card">
      <text class="h">③ 引导拆解</text>
      <BranchPicker v-if="!store.branch" :scaffold-level="level" @pick="pick" />

      <!-- 分支 A 固化 -->
      <view v-else-if="store.branch === 'SCRIPT'">
        <view class="qbox">
          <text class="qlabel">第 {{ store.curStep }}/{{ store.totalSteps }} 题</text>
          <text class="q">{{ store.scriptPrompt }}</text>
        </view>
        <DepthMeter
          v-if="store.depth"
          :total="store.depth.total"
          :tier="store.depth.tier"
          :dims="store.depth.dims"
          :one-line="store.depth.oneLine"
        />
        <view v-if="lastOutcome && !lastOutcome.passed" class="note">{{ lastOutcome.note }}</view>
        <template v-if="!store.scriptDone">
          <textarea v-model="answer" class="ta" placeholder="写下你的作答…" />
          <button class="btn" :disabled="busy" @click="submitScript">提交</button>
        </template>
        <template v-else>
          <view class="note ok">固化路径已走完 ✓</view>
          <button class="btn" @click="toStructure">④ 去结构化输出</button>
          <button class="btn ghost" @click="scriptThenAi">再用 AI 追问补盲点 →</button>
        </template>
      </view>

      <!-- 分支 B AI（含 SCRIPT_THEN_AI 补盲点） -->
      <view v-else>
        <view v-if="aiStream" class="qbox"><text class="q">{{ aiStream }}</text></view>
        <DepthMeter
          v-if="store.depth"
          :total="store.depth.total"
          :tier="store.depth.tier"
          :dims="store.depth.dims"
          :one-line="store.depth.oneLine"
        />
        <view v-if="aiClosed" class="note">本追问点已收束：{{ closeSummary }}</view>
        <template v-if="!aiClosed">
          <textarea v-model="answer" class="ta" placeholder="回答 AI 的追问…" />
          <button class="btn" :disabled="busy" @click="submitAi">提交并继续追问</button>
        </template>
        <button class="btn ghost" @click="aiEnough">够了，去结构化 →</button>
      </view>
    </view>

    <!-- ④ 结构化输出 -->
    <view v-else-if="step === 'STRUCTURE'" class="card">
      <text class="h">④ 结构化输出</text>
      <button v-if="!structureData" class="btn" :disabled="busy" @click="toStructure">
        生成结构（金字塔/MECE）
      </button>

      <template v-else>
        <view class="guidance">{{ structureData.guidance }}</view>

        <!-- AI 给出的结构 / 骨架 -->
        <view v-if="structureData.outline" class="outline">
          <view v-for="(g, i) in groupsOf(structureData.outline)" :key="i" class="grp">
            <text class="concl">结论：{{ conclusionOf(g) }}</text>
            <text v-for="(p, j) in g.points || []" :key="j" class="pt">· {{ p }}</text>
          </view>
        </view>
        <view v-if="structureData.score" class="meta">
          结论先行度 {{ structureData.score.leadConclusionRatio }} ·
          论据 {{ structureData.score.evidenceCount }} 条 ·
          含事实比 {{ structureData.score.factRatio }}
        </view>

        <!-- L2 填结论 / L3 自做：用户亲自提交产出（升档 gate 唯一口径 §9.4） -->
        <template v-if="needUserSubmit && !userResult">
          <text class="h2">你的产出（自己写结论句 / 拆结构）</text>
          <textarea
            v-model="userContent"
            class="ta"
            placeholder="按金字塔写：每组先写一句结论，再列论据（数据/事实）"
          />
          <button class="btn" :disabled="busy" @click="submitUserStructure">提交我的产出</button>
        </template>

        <!-- 提交后点评 + L3 逐条挑错 -->
        <view v-if="userResult" class="critique">
          <text class="comment">{{ userResult.comment }}</text>
          <text v-for="(c, i) in userResult.critiques" :key="i" class="cline">⚠ {{ c }}</text>
          <view class="meta">
            你的结论先行度 {{ userResult.score.leadConclusionRatio }} ·
            含事实比 {{ userResult.score.factRatio }}
          </view>
        </view>

        <!-- 救火微训练回看（§12） -->
        <view v-if="store.isFirescue && microQuestions.length" class="micro">
          <text class="h2">🚒 30 秒微训练：AI 替你做的关键判断</text>
          <text v-for="(q, i) in microQuestions" :key="i" class="qline">{{ i + 1 }}. {{ q }}</text>
          <textarea
            v-model="microAnswer"
            class="ta"
            placeholder="用一句「因为…所以…」复述其中一个判断的理由"
          />
          <button class="btn" :disabled="busy" @click="submitMicro">提交微训练</button>
          <view v-if="microResult" class="note" :class="{ ok: microResult.passed }">
            {{ microResult.note }}
          </view>
        </view>

        <!-- 进入 ⑤ 的条件：非用户提交档已完成 或 用户已提交 -->
        <button
          v-if="(structureDone || userResult) && !store.isFirescue"
          class="btn"
          @click="toReverse"
        >
          ⑤ 去反向训练
        </button>
        <button v-if="store.isFirescue && structureDone" class="btn" @click="finish">
          完成并归档（带走产物）
        </button>
      </template>
    </view>

    <!-- ⑤ 反向训练 -->
    <view v-else-if="step === 'REVERSE'" class="card">
      <text class="h">⑤ 反向训练</text>
      <text class="tip">AI 扮演质疑者，检验你的结构是否站得住。</text>
      <button v-if="!reverseText && !reverseStreaming" class="btn" @click="toReverse">
        开始接受质疑
      </button>
      <view v-if="reverseText" class="qbox"><text class="q">{{ reverseText }}</text></view>
      <button v-if="reverseText && !reverseStreaming" class="btn" :disabled="busy" @click="finish">
        完成并归档
      </button>
    </view>

    <!-- 归档结果：本次雷达 + 调档激励 -->
    <view v-if="closeResult" class="card result">
      <text class="h">🎉 本次训练完成</text>
      <view v-if="closeResult.radar" class="radar">
        <view class="rrow"><text class="rl">结论先行(我)</text><text class="rv">{{ closeResult.radar.leadConclusionUser }}</text></view>
        <view class="rrow"><text class="rl">论据充分</text><text class="rv">{{ closeResult.radar.evidenceSufficiency }}</text></view>
        <view class="rrow"><text class="rl">追问穿透</text><text class="rv">{{ closeResult.radar.penetration }}</text></view>
        <view class="rrow"><text class="rl">独立完成</text><text class="rv">{{ closeResult.radar.independence }}</text></view>
        <view class="rrow"><text class="rl">换位视野</text><text class="rv">{{ closeResult.radar.roleViewVision }}</text></view>
      </view>
      <view v-if="closeResult.scaffoldAdjustment" class="adj">
        <text v-if="closeResult.scaffoldAdjustment.changed" class="up">
          🔓 档位变化：{{ closeResult.scaffoldAdjustment.before }} → {{ closeResult.scaffoldAdjustment.after }}
        </text>
        <text class="hint">{{ closeResult.scaffoldAdjustment.unlockHint }}</text>
      </view>
      <button class="btn" @click="restart">再练一次</button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.page {
  padding: 24rpx;
}
.topbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 12rpx 0 20rpx;
}
.turn {
  font-size: 22rpx;
  color: $mf-text-dim;
}
.card {
  background: $mf-grad-surface;
  border: 1rpx solid $mf-border-soft;
  border-radius: $mf-radius;
  padding: 28rpx;
  display: flex;
  flex-direction: column;
  gap: 18rpx;
  margin-bottom: 20rpx;
  box-shadow: $mf-shadow;
}
.h {
  font-size: 32rpx;
  font-weight: 700;
  color: $mf-text;
}
.h2 {
  font-size: 24rpx;
  color: $mf-text-dim;
  margin-top: 8rpx;
}
.tip {
  font-size: 22rpx;
  color: $mf-text-dim;
}
.scenarios {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16rpx;
}
.scard {
  background: $mf-surface-2;
  border: 2rpx solid $mf-border;
  border-radius: 14rpx;
  padding: 20rpx 8rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8rpx;
  transition: border-color 0.15s ease, transform 0.15s ease;
}
.scard.on {
  border-color: $mf-violet;
  box-shadow: 0 0 0 3rpx rgba(167, 139, 250, 0.2);
}
.si {
  font-size: 40rpx;
}
.sn {
  font-size: 22rpx;
  color: $mf-text;
}
.fw,
.modes {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
}
.chip {
  font-size: 22rpx;
  color: $mf-text-dim;
  border: 1rpx solid $mf-border;
  border-radius: 999rpx;
  padding: 8rpx 18rpx;
}
.chip.on {
  color: $mf-violet;
  border-color: $mf-violet;
}
.ta {
  width: 100%;
  min-height: 180rpx;
  background: $mf-surface-2;
  border-radius: 14rpx;
  padding: 18rpx;
  font-size: 24rpx;
  color: $mf-text;
  box-sizing: border-box;
}
.qbox {
  background: $mf-surface-2;
  border-left: 6rpx solid $mf-violet;
  border-radius: 12rpx;
  padding: 20rpx;
}
.qlabel {
  font-size: 20rpx;
  color: $mf-violet;
}
.q {
  display: block;
  margin-top: 8rpx;
  font-size: 26rpx;
  color: $mf-text;
  line-height: 1.6;
}
.note {
  font-size: 22rpx;
  color: $mf-warn;
}
.note.ok {
  color: $mf-success;
}
.guidance {
  font-size: 23rpx;
  color: $mf-violet;
  background: rgba(124, 92, 240, 0.12);
  border-radius: 12rpx;
  padding: 16rpx;
  line-height: 1.6;
}
.btn {
  background: $mf-grad-violet;
  color: #fff;
  border-radius: 12rpx;
  font-size: 26rpx;
  font-weight: 600;
  margin-top: 8rpx;
  box-shadow: 0 8rpx 22rpx rgba(124, 92, 240, 0.32);
}
.btn.ghost {
  background: transparent;
  border: 1rpx solid $mf-border;
  color: $mf-text-dim;
}
.outline {
  display: grid;
  grid-template-columns: 1fr;
  gap: 14rpx;
}
.grp {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
}
.concl {
  font-size: 26rpx;
  font-weight: 600;
  color: $mf-violet;
}
.pt {
  display: block;
  font-size: 22rpx;
  color: $mf-text;
  margin-top: 6rpx;
}
.meta {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.critique {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
}
.comment {
  font-size: 24rpx;
  color: $mf-text;
}
.cline {
  font-size: 22rpx;
  color: $mf-warn;
  line-height: 1.5;
}
.micro {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  border-top: 1rpx dashed $mf-border;
  padding-top: 16rpx;
}
.qline {
  font-size: 23rpx;
  color: $mf-text;
  line-height: 1.6;
}
.result .radar {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}
.rrow {
  display: flex;
  justify-content: space-between;
}
.rl {
  font-size: 22rpx;
  color: $mf-text-dim;
}
.rv {
  font-size: 24rpx;
  font-weight: 600;
  color: $mf-violet;
}
.adj {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
}
.adj .up {
  font-size: 24rpx;
  color: $mf-success;
}
.adj .hint {
  font-size: 22rpx;
  color: $mf-text-dim;
}

/* —— 桌面端：卡片集合多列网格 —— */
/* #ifdef H5 */
@media (min-width: 700px) {
  .scenarios {
    grid-template-columns: repeat(5, 1fr);
  }
  .outline {
    grid-template-columns: repeat(2, 1fr);
  }
}
/* #endif */
</style>
