// 定向验证：修复1（L1 升档死锁）+ 修复2（delta 服务端计算）
const BASE = 'http://localhost:8080';
let U = '';
let pass = 0, fail = 0;

function ok(name, cond, extra = '') {
  if (cond) { pass++; console.log(`  ✔ ${name} ${extra}`); }
  else { fail++; console.log(`  ✘ ${name} ${extra}`); }
}

async function api(method, path, body, headers = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-User-Id': U, ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}

async function sse(path, body) {
  const res = await fetch(BASE + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-User-Id': U },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  return { status: res.status, text };
}

const scriptAnswers = [
  '我要解决的问题是：帮老板在明天的会上，搞清楚项目延期的真实原因和补救方案。',
  '默认的前提至少有两条：1.假设依赖方的排期不可谈判；2.假设上线日期不能动，这两个前提未必成立。',
  '依赖方排期：惯例，因为合同里没写死，是大家默认的假设\n上线日期：事实，合同承诺，不可动摇',
  '如果推翻「依赖方排期不可谈判」这个惯例，新解法是：用我们的测试资源换他们提前一周交付，因为这通过资源互换机制改变了双方的激励。',
];
const userOutline = '项目延期风险已得到控制\n- 进度完成 80%，剩余 2 个节点\n- 2 项风险均有预案，预计 6 月 20 日前消除';

// 找一个 TRAIN 组用户（HOLDOUT 会被强制救火，走不了训练流）
for (let i = 0; i < 10; i++) {
  U = `fix1-u${Date.now()}-${i}`;
  const r = await api('POST', '/api/sessions', { scenarioCode: 'work_report', frameworkCode: 'first_principle' });
  if (r.json?.data?.experimentGroup === 'TRAIN') {
    // 用这个会话直接开测
    var firstSession = r.json.data;
    break;
  }
}
console.log(`== 用户 ${U}（TRAIN 组，未做基线 → 初始 L1） ==`);
ok('初始档位为 L1', firstSession?.scaffoldLevel === 'L1', `level=${firstSession?.scaffoldLevel}`);

async function runSession(n, existing) {
  let s = existing;
  if (!s) {
    const r = await api('POST', '/api/sessions', { scenarioCode: 'work_report', frameworkCode: 'first_principle' });
    s = r.json.data;
  }
  const sid = s.id;
  await api('POST', `/api/sessions/${sid}/dump`, { rawDump: '项目延期了，老板要说法，我有一堆零散想法。' });
  await api('PUT', `/api/sessions/${sid}/probe/branch`, { branch: 'SCRIPT' });
  for (const a of scriptAnswers) {
    await api('POST', `/api/sessions/${sid}/probe/script/step`, { answer: a });
  }

  if (n === 1) {
    // 修复2验证：两轮 AI 追问，score 事件的 delta 必须等于 total(本轮) - total(上一轮)
    await api('PUT', `/api/sessions/${sid}/probe/branch`, { branch: 'SCRIPT_THEN_AI' });
    const before = await api('GET', `/api/sessions/${sid}`);
    const prevTotal = before.json?.data?.depthTotal ?? 0; // 固化阶段最后一步的总分
    const r1 = await sse(`/api/sessions/${sid}/probe/ai`, { answer: '短答' }); // 低分轮
    const r2 = await sse(`/api/sessions/${sid}/probe/ai`, { answer: '我质疑一个前提：上线日期未必不可动。因为合同机制传导到排期，根因在激励。我修正之前的判断。' }); // 高分轮
    const score1 = JSON.parse([...r1.text.matchAll(/^event:score\ndata:(.+)$/gm)][0][1]);
    const score2 = JSON.parse([...r2.text.matchAll(/^event:score\ndata:(.+)$/gm)][0][1]);
    ok('修复2: 第1轮 delta = t1 - 会话当前分', score1.delta === score1.total - prevTotal, `prev=${prevTotal} t1=${score1.total} d1=${score1.delta}`);
    ok('修复2: 第2轮 delta = t2 - t1', score2.delta === score2.total - score1.total, `t2=${score2.total} d2=${score2.delta} 期望=${score2.total - score1.total}`);
    await api('POST', `/api/sessions/${sid}/probe/close`);
  }

  const us = await api('POST', `/api/sessions/${sid}/structure/user`, { content: userOutline });
  if (n === 1) ok('④ 用户产出提交(L1 也可亲自做)', us.json?.code === 0 && us.json.data.score.leadConclusionRatio >= 0.7, `lead=${us.json?.data?.score?.leadConclusionRatio}`);

  const ar = await api('POST', `/api/sessions/${sid}/archive`);
  return ar.json?.data;
}

const c1 = await runSession(1, firstSession);
ok('修复1: 会话1 独立完成度=70（probe 0.5 + ④实际参与 0.2）', c1?.radar?.independence === 70, `indep=${c1?.radar?.independence}`);
ok('修复1: 会话1 计入达标(再练2次解锁L2)', c1?.scaffoldAdjustment?.unlockHint?.includes('再练 2 次'), `hint=${c1?.scaffoldAdjustment?.unlockHint}`);

const c2 = await runSession(2);
ok('修复1: 会话2 连续达标(再练1次)', c2?.scaffoldAdjustment?.unlockHint?.includes('再练 1 次'), `hint=${c2?.scaffoldAdjustment?.unlockHint}`);

const c3 = await runSession(3);
ok('修复1: 会话3 触发 L1→L2 自动升档', c3?.scaffoldAdjustment?.changed === true && c3?.scaffoldAdjustment?.after === 'L2',
  `before=${c3?.scaffoldAdjustment?.before} after=${c3?.scaffoldAdjustment?.after} changed=${c3?.scaffoldAdjustment?.changed}`);

console.log(`\n==== 定向验证: ${pass} 通过, ${fail} 失败 ====`);
process.exit(fail ? 1 : 0);
