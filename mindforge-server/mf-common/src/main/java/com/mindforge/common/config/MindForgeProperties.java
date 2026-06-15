package com.mindforge.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

/**
 * §5 全局配置参数表的类型化门面。生产对应 Nacos 热更，M1 落 application.yml。
 * 「代码不得硬编码 N/M/X/阈值」——所有占位值统一从此处读取。
 */
@Data
@ConfigurationProperties(prefix = "mindforge")
public class MindForgeProperties {

    private Auth auth = new Auth();
    private Quota quota = new Quota();
    private Probe probe = new Probe();
    private Scoring scoring = new Scoring();
    private Scaffold scaffold = new Scaffold();
    private Retest retest = new Retest();
    private Holdout holdout = new Holdout();
    private Transfer transfer = new Transfer();
    private Microtrain microtrain = new Microtrain();
    private Penetration penetration = new Penetration();
    private Stream stream = new Stream();
    private Context context = new Context();

    @Data
    public static class Auth {
        private Jwt jwt = new Jwt();

        @Data
        public static class Jwt {
            /** HS256 签名密钥，需 ≥32 字节（256 位）。生产从 Nacos/密钥管理注入，勿提交真密钥。 */
            private String secret = "mindforge-local-dev-hs256-secret-please-change-0123456789";
            private long ttlSeconds = 604800; // 7 天
        }
    }

    @Data
    public static class Quota {
        private int probeDaily = 30;        // quota.probe.daily
        private int probePerPoint = 5;      // quota.probe.perPoint
        private int insightDaily = 3;       // quota.insight.daily
        private int pptDaily = 10;          // quota.ppt.daily
        private long tokenUserDaily = 200000; // quota.token.userDaily
    }

    @Data
    public static class Probe {
        private int hintDeltaThreshold = 3;   // probe.hint.deltaThreshold
        private int hintTriggerRounds = 2;    // probe.hint.triggerRounds
        private int scriptStepRetryMax = 5;   // probe.script.stepRetryMax
        private double temperature = 0.7;     // probe.temperature
        /** §9 M1 先上 4 条固化脚本。 */
        private List<String> scriptM1 = List.of("FIRST_PRINCIPLE", "ROOT_ARROW", "REDUCE_CORE", "DIALECTIC");
    }

    @Data
    public static class Scoring {
        private int passMinDim = 2;           // scoring.pass.minDim（固化步质量达标）
        private int consistencyRepeat = 5;    // scoring.consistency.repeat
        private int consistencyStdMax = 6;    // scoring.consistency.stdMax
        private double consistencyTierAgree = 0.80; // scoring.consistency.tierAgree
        private double validityRhoMin = 0.7;  // scoring.validity.rhoMin
        private int calibrationMinSamples = 50; // scoring.calibration.minSamples
        private double temperature = 0.2;     // scoring.temperature
    }

    @Data
    public static class Scaffold {
        private int upgradeConsecutive = 3;       // scaffold.upgrade.consecutive
        private double upgradeIndependence = 0.60; // scaffold.upgrade.independence
        private double upgradeLeadConclusion = 0.70; // scaffold.upgrade.leadConclusion
        private int downgradeHintPerSession = 3;  // scaffold.downgrade.hintPerSession
        private int downgradeConsecutive = 2;     // scaffold.downgrade.consecutive
        private boolean upgradeUserProducedOnly = true; // scaffold.upgrade.userProducedOnly
        /** scaffold.indep.weights，和为 1。 */
        private Map<String, Double> indepWeights = Map.of("probe", 0.5, "structure", 0.4, "roleview", 0.1);
    }

    @Data
    public static class Retest {
        private int triggerWeeks = 4;     // retest.triggerWeeks
        private int triggerSessions = 8;  // retest.triggerSessions
    }

    @Data
    public static class Holdout {
        private double ratio = 0.10;      // holdout.ratio
    }

    @Data
    public static class Transfer {
        private int recallDaysMin = 3;    // transfer.recallDays 下界
        private int recallDaysMax = 7;    // transfer.recallDays 上界
        private int rewardPoints = 50;    // transfer.reward.points
    }

    @Data
    public static class Microtrain {
        private List<String> dims = List.of("D1", "D2"); // microtrain.dims
        private int passMinDim = 2;       // microtrain.pass.minDim
    }

    @Data
    public static class Penetration {
        private int normScriptCap = 100;     // penetration.norm.scriptCap
        private double normAiRoundWeight = 0.3; // penetration.norm.aiRoundWeight
        private Map<String, Double> mergeWeights = Map.of("script", 0.5, "ai", 0.5); // penetration.merge.weights
    }

    @Data
    public static class Stream {
        private int idempotencyTtl = 600; // stream.idempotency.ttl（秒）
    }

    @Data
    public static class Context {
        private int compressMaxTurns = 12; // context.compress.maxTurns
    }
}
