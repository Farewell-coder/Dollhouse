package com.dollhouse.app.ui.provider

import android.app.Activity
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollhouse.app.ai.ModelRules
import com.dollhouse.app.ai.Provider
import com.dollhouse.app.data.ModelStore
import com.dollhouse.app.data.ProviderStore
import com.dollhouse.app.ui.compose.ComposeHost
import com.dollhouse.app.ui.qzx.QzxDialog
import com.dollhouse.app.ui.qzx.QzxIconButton
import com.dollhouse.app.ui.qzx.QzxList
import com.dollhouse.app.ui.qzx.QzxPage
import com.dollhouse.app.ui.qzx.QzxRowAction
import com.dollhouse.app.ui.qzx.QzxStateKind
import com.dollhouse.app.ui.qzx.QzxColors
import com.dollhouse.app.ui.compose.DhTokens
import com.dollhouse.app.ui.design.DhDesign
import com.dollhouse.app.ui.compose.pressable
import com.dollhouse.app.ui.theme.Design
import com.dollhouse.app.ui.theme.Icons
import com.dollhouse.app.ui.theme.UiKit

/**
 * 【职责】供应商列表页（一级页）。
 *
 * 【交互】搜索实时过滤；行内「更多」菜单提供 重命名 / 删除；右上角「+」新增、导出按钮导出 JSON。
 *
 * 【迁移】r7 起正文改为 Jetpack Compose。**对外契约一字未动**：
 *   仍是 `object` + `@JvmStatic build(act): View`，仍由 [ProviderNav] 分派。
 *
 * 【为什么页根还是 View】[ProviderNav.render] 收的是 `View`，且
 *   [com.dollhouse.app.ui.theme.GlobalBackground] 要把背景图铺在**页根的 background** 上。
 *   这里用 [ComposeHost.createView] 产出 `ComposeView` 当「页」，内部 100% Compose。
 *
 * 【坑】① 禁用中的供应商行整体降对比度但不隐藏 —— 用户要能看到自己禁用了什么；
 *        ② 删除必须二次确认，且文案要写清会连带删掉几个模型（级联删除不可逆）；
 *        ③ 所有列表操作落盘后立即重组本页，不用缓存行对象。
 */
object ProviderListPage {

    @JvmStatic
    fun build(act: Activity): View {
        ComposeHost.installForActivity(act)
        return ComposeHost.createView(act) { ListContent(act) }
    }

    /** 页面正文（Compose）。 */
    @Composable
    private fun ListContent(act: Activity) {
        val c = QzxColors
        // 每次落盘后 revision 自增，触发重读 ProviderStore（与 View 版「重建本页」等价）。
        var revision by remember { mutableStateOf(0) }
        var query by remember { mutableStateOf("") }
        val all = remember(revision) { ProviderStore.providers(act) }

        // 弹窗状态：null 表示不显示。
        var menuFor by remember { mutableStateOf<Provider?>(null) }
        var renameFor by remember { mutableStateOf<Provider?>(null) }
        var warnText by remember { mutableStateOf<String?>(null) }
        var deleteFor by remember { mutableStateOf<Provider?>(null) }

        val shown = remember(all, query) {
            val q = query.trim().lowercase()
            all.filter { q.isEmpty() || it.name.lowercase().contains(q) }
        }
        // 【模型数要在组合期算】QzxList 的 DSL lambda 不是 @Composable，
        //   原来在 ProviderRow 内部读盘，现在提到这里一次性算好。
        val modelCounts: Map<String, Int> = remember(all) {
            all.associate { it.id to ModelStore.modelsOf(act, it.id).size }
        }

        QzxPage(
            title = "供应商",
            subtitle = "共 " + all.size + " 个供应商",
            onBack = { ProviderNav.handleBack(act) },
            backIconRes = Icons.IC_ARROW_LEFT,
            actions = {
                // 【v0.2.8·顶栏「导出配置」已删】它只导供应商与模型（旧 `ExportSheet`），
                //   语义上不是「备份」，却与设置页的全量备份、人偶页的导出角色卡
                //   并列为三个同名的「导出」入口 —— 用户无法从措辞判断换机该点哪个。
                //   它能导出的内容已被全量存档逐字段覆盖，故收敛到设置页那一条通道。
                //   【为什么保留「导入配置文件」】它是**外部来源**（Aivora / AEX / AKCP）
                //   的入口，全量存档无法替代；删掉等于断了跨软件互通这条路。
                QzxIconButton(
                    iconRes = Icons.IC_DOWNLOAD,
                    a11yName = "导入配置文件",
                ) { com.dollhouse.app.ui.widget.AexImportSheet.show(act) }
                QzxIconButton(
                    iconRes = Icons.IC_PLUS,
                    a11yName = "新建供应商",
                    tint = QzxColors.accent,
                ) { ProviderNav.openNewProvider(act) }
            }
        ) {
            QzxList {
                section("search") {
                    search(
                        hint = "搜索供应商名称",
                        query = query,
                        iconRes = Icons.IC_ZOOM_IN,
                        clearIconRes = Icons.IC_CLOSE,
                    ).onQueryChange { query = it }
                }
                section("list") {
                    if (shown.isEmpty()) {
                        if (all.isEmpty()) {
                            // 【动作口径】「一个都没配」才给「添加供应商」；
                            //   「没有匹配」只是搜索无果，不该给新建入口。
                            state(
                                title = "还没有配置任何供应商。",
                                iconRes = Icons.IC_LAYERS,
                                kind = QzxStateKind.Empty,
                            )
                            item("添加供应商", iconRes = Icons.IC_PLUS).arrow().onClick {
                                ProviderNav.openNewProvider(act)
                            }
                        } else {
                            state(
                                title = "没有匹配的供应商。",
                                iconRes = Icons.IC_LAYERS,
                                kind = QzxStateKind.Empty,
                            )
                        }
                    } else {
                        for (p in shown) {
                            val count = modelCounts[p.id] ?: 0
                            // 【富行】旧 ProviderRow 是「首字母圆头像 + 名称 + 模型数 + 更多按钮」。
                            //   rich 行给「标题 + 副说明 + 一排动作」—— 首字母圆头像换成通用图标，
                            //   这是唯一可感知的形态差异（首字母不是信息，只是占位）。
                            rich(
                                title = p.name,
                                desc = count.toString() + " 个模型" + if (p.enabled) "" else " · 已停用",
                                iconRes = Icons.IC_SERVER,
                                onClick = { ProviderNav.openDetail(act, p.id) },
                                actions = listOf(
                                    QzxRowAction("更多") { menuFor = p },
                                ),
                            )
                        }
                    }
                }
            }
        }

        // —— 行内「更多」菜单 ——
        menuFor?.let { p ->
            QzxDialog(
                visible = true,
                title = p.name,
                dismissText = "取消",
                onDismiss = { menuFor = null },
            ) {
                QzxList {
                    section("menu", flat = true) {
                        item("重命名", iconRes = Icons.IC_SIGNATURE).arrow().onClick {
                            menuFor = null
                            renameFor = p
                        }
                        item("删除", iconRes = Icons.IC_TRASH).danger().arrow().onClick {
                            menuFor = null
                            deleteFor = p
                        }
                    }
                }
            }
        }

        // —— 重命名 ——
        renameFor?.let { p ->
            var name by remember(p.id) { mutableStateOf(p.name) }
            QzxDialog(
                visible = true,
                title = "重命名供应商",
                confirmText = "保存",
                dismissText = "取消",
                onDismiss = { renameFor = null },
                onConfirm = {
                    val n = name.trim()
                    when {
                        n.isEmpty() -> warnText = "名称不能为空"
                        n == p.name -> Unit
                        ModelRules.nameExists(ProviderStore.providers(act), n, p.id) ->
                            warnText = "已有同名供应商，换一个名字"
                        else -> {
                            p.name = n
                            ProviderStore.saveProvider(act, p)
                            revision++
                        }
                    }
                }
            ) {
                QzxList {
                    section("rename") {
                        input("供应商名称", name).hint("供应商名称").onValueChange { name = it }
                    }
                }
            }
        }

        // —— 校验失败提示 ——
        warnText?.let { msg ->
            QzxDialog(
                visible = true,
                title = "无法重命名",
                message = msg,
                confirmText = "知道了",
                onConfirm = { warnText = null },
                onDismiss = { warnText = null },
            )
        }

        // —— 删除二次确认 ——
        deleteFor?.let { p ->
            val count = remember(p.id) { ModelStore.modelsOf(act, p.id).size }
            QzxDialog(
                visible = true,
                title = "删除供应商",
                message = "「" + p.name + "」将被删除，它名下的 " + count + " 个模型会一并删除，删除后无法恢复。",
                confirmText = "删除",
                dismissText = "取消",
                confirmDestructive = true,
                onDismiss = { deleteFor = null },
                onConfirm = {
                    ProviderStore.deleteProvider(act, p.id)
                    deleteFor = null
                    revision++
                }
            )
        }
    }

}