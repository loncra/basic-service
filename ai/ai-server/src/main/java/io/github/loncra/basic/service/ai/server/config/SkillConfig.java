package io.github.loncra.basic.service.ai.server.config;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 技能配置
 *
 * @author maurice.chen
 */
@Data
@Component
@NoArgsConstructor
@ConfigurationProperties("loncra.basic-service.ai.app.skill")
public class SkillConfig {

    private String repositoryPath = "./.skill/repository";

    private String releasePath = "./.skill/release/";

    private String filename = "SKILL.md";

    private String clarification = """
            ## Clarify before controlled tools
            These tools are blocked until clarify finishes: ${name}.
            Hard rule: never call a gated tool before `clarify_exit`.
            <#if type??>
            Before calling any gated tool, activate the `${type.id}` group, then follow its `clarify_enter` / `clarify_ask` / `clarify_exit` flow.
            <#else>
            Call clarify_enter first. If information is missing, call clarify_ask and fill payload with the QuestionnairePayload schema, then clarify_exit, then the gated tool.
            </#if>
            """;

    private String contentTemplate = """
            ---
            name: ${id}
            description: Use when the task needs <#if tags?? && tags?has_content>${tags?join(", ")}</#if>. Then call reset_equipped_tools with to_activate containing "${id}".
            ---
            
            # ${name}
            
            Synced at: ${creationTime}
            Tool group: `${id}`
            
            ## How to use
            1. Call `reset_equipped_tools` with `to_activate: ["${id}"]`
            2. Call the tools below as needed
            3. Deactivate the group when finished
            <#if clarification?? && clarification?has_content>
            
            ${clarification}
            </#if>
            <#if additionalInformation?? && additionalInformation?has_content>
            
            ${additionalInformation}
            </#if>
            """;

}
