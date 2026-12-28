package io.vaultix.vaultix.ui.security

/** 安全中心摘要卡的风险筛选维度。 */
enum class SecurityFilter { ALL, COMPROMISED, WEAK, REUSED, MISSING }

/** 点选筛选：再次点击已选中的胶囊回到「全部」，交互直觉、不需要额外重置按钮。 */
fun nextSecurityFilter(current: SecurityFilter, clicked: SecurityFilter): SecurityFilter =
    if (current == clicked) SecurityFilter.ALL else clicked

/** 某风险分组在给定筛选下是否展示。 */
fun isSecuritySectionVisible(current: SecurityFilter, section: SecurityFilter): Boolean =
    current == SecurityFilter.ALL || current == section
