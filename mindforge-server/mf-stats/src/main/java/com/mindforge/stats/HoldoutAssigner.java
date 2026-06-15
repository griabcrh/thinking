package com.mindforge.stats;

import com.mindforge.common.config.MindForgeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Holdout 分组（§11.2）。新用户注册时按 holdout.ratio 随机分 TRAIN / HOLDOUT，全程固定。
 * HOLDOUT 组仅救火、不做训练、跳过微训练回看（保证对照纯净）。
 */
@Service
@RequiredArgsConstructor
public class HoldoutAssigner {

    public enum Group { TRAIN, HOLDOUT }

    private final MindForgeProperties props;

    public Group assign() {
        double r = ThreadLocalRandom.current().nextDouble();
        return r < props.getHoldout().getRatio() ? Group.HOLDOUT : Group.TRAIN;
    }
}
