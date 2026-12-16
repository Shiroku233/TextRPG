package com.textrpg.core.content.load;

import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.catalog.CapabilityCatalog;
import com.textrpg.core.content.catalog.GoalCatalog;
import com.textrpg.core.content.catalog.LabelCatalog;
import com.textrpg.core.content.catalog.LootCatalog;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.content.catalog.StatusCatalog;
import com.textrpg.core.content.catalog.SymbolCatalog;
import com.textrpg.core.model.capability.CapabilityDef;

import java.util.List;

/**
 * 模板加载器：{@code content/template/} 的**唯一入口**。
 * <p>
 * 模板 = 名词表（原型、动词、状态、AI、显示名、符号、能力）。
 * 规则不算模板——规则是行为，由 {@code RuleLoader} 负责。
 * <p>
 * 为什么要有这个类：
 * <ul>
 *   <li>谁读文件一目了然：模板文件只在这里被打开；</li>
 *   <li>一次会话只解析一遍，避免引擎内部各自加载；</li>
 *   <li>测试可以整体替换模板，而不必写死资源路径。</li>
 * </ul>
 */
public final class TemplateLoader {

    public static final String DEFAULT_DIR = "/content/template/";

    private TemplateLoader() {}

    /**
     * 一次加载全部模板。
     *
     * @param dir 模板目录，以 {@code /} 结尾；默认 {@link #DEFAULT_DIR}
     */
    public static Templates load(String dir) {
        String base = dir.endsWith("/") ? dir : dir + "/";
        PrototypeCatalog prototypes = PrototypeCatalog.load(base + "prototypes.yaml");
        LootCatalog loot = LootCatalog.load(base + "loot.yaml");
        loot.validate(prototypes);
        ActionCatalog actions = ActionCatalog.load(base + "actions.yaml");
        return new Templates(
                prototypes,
                actions,
                StatusCatalog.load(base + "statuses.yaml"),
                LabelCatalog.load(base + "labels.yaml"),
                SymbolCatalog.load(base + "symbols.yaml"),
                AiCatalog.load(base + "ai.yaml", actions),
                CapabilityCatalog.load(base + "capabilities.yaml"),
                GoalCatalog.load(base + "goals.yaml"),
                loot);
    }

    public static Templates load() {
        return load(DEFAULT_DIR);
    }

    /**
     * 一次会话用到的全部模板。
     */
    public record Templates(PrototypeCatalog prototypes,
                            ActionCatalog actions,
                            StatusCatalog statuses,
                            LabelCatalog labels,
                            SymbolCatalog symbols,
                            AiCatalog ai,
                            List<CapabilityDef> capabilities,
                            GoalCatalog goals,
                            LootCatalog loot) {

        public Templates {
            capabilities = List.copyOf(capabilities);
        }
    }
}
