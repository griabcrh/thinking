package com.mindforge.roleview;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.scenario.ScenarioCatalog;
import com.mindforge.scenario.model.Persona;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 角色视角「先猜后揭晓」（§13）。用户先写预判 → 系统揭晓该 Persona 关注维度
 * → 逐条对比命中/遗漏 → 命中率写入雷达「换位视野度」。
 */
@Service
@RequiredArgsConstructor
public class RoleViewService {

    private final ScenarioCatalog catalog;

    public RevealResult reveal(String personaCode, String question, List<String> userGuess) {
        Persona persona = catalog.persona(personaCode)
                .orElseThrow(() -> BizException.of(ErrorCode.PARAM_INVALID, "未知角色: " + personaCode));
        List<String> focus = persona.getFocusDims();
        List<String> hits = new ArrayList<>();
        List<String> misses = new ArrayList<>(focus);

        if (userGuess != null) {
            for (String g : userGuess) {
                focus.stream()
                        .filter(f -> match(g, f))
                        .findFirst()
                        .ifPresent(f -> {
                            if (!hits.contains(f)) {
                                hits.add(f);
                            }
                            misses.remove(f);
                        });
            }
        }
        double hitRatio = focus.isEmpty() ? 0 : (double) hits.size() / focus.size();
        return new RevealResult(personaCode, question, focus, hits, misses,
                Math.round(hitRatio * 100.0) / 100.0,
                persona.getName() + "视角下，最关心：" + String.join("、", focus));
    }

    /** 命中判定：互相包含即算命中（轻量）。 */
    private boolean match(String guess, String dim) {
        if (guess == null) {
            return false;
        }
        String g = guess.trim();
        return !g.isBlank() && (dim.contains(g) || g.contains(dim));
    }

    @Data
    @AllArgsConstructor
    public static class RevealResult {
        private String personaCode;
        private String question;
        private List<String> revealDims;
        private List<String> hits;
        private List<String> misses;
        /** 换位视野度 */
        private double hitRatio;
        private String analysis;
    }
}
