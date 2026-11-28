package com.dollhouse.app.ui.chat

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollhouse.app.MainActivity
import com.dollhouse.app.data.ChatDraftStore
import com.dollhouse.app.data.PetPrefs
import com.dollhouse.app.ui.compose.ComposeHost
import com.dollhouse.app.ui.qzx.QzxDialog
import com.dollhouse.app.ui.qzx.QzxList
import com.dollhouse.app.ui.qzx.QzxPage
import com.dollhouse.app.ui.qzx.QzxRowAction
import com.dollhouse.app.ui.qzx.QzxStateKind
import com.dollhouse.app.ui.compose.DhTokens
import com.dollhouse.app.ui.compose.PageStack
import com.dollhouse.app.ui.design.DhDesign
import com.dollhouse.app.ui.theme.Icons
import org.json.JSONObject

/** 同一好友的会话管理；好友身份、人格、记忆不随会话复制。 */
object ConversationHistoryPage {
    const val PREFIX = "chat:conversations:"
    @JvmStatic fun open(act: MainActivity, personaId: String) {
        if (personaId.isEmpty()) return
        PageStack.push(act, PREFIX + personaId) { buildPage(act, personaId) }
    }
    @JvmStatic fun buildPage(act: MainActivity, personaId: String): View {
        ComposeHost.installForActivity(act)
        return ComposeHost.createView(act) { Content(act, personaId) }
    }
    @Composable private fun Content(act: MainActivity, personaId: String) {
        var rev by remember { mutableStateOf(0) }
        val entries: List<Triple<String, String, Long>> = remember(rev) {
            val arr = ChatSessions.forDoll(act, personaId)
            (0 until arr.length()).mapNotNull { index ->
                val item = arr.optJSONObject(index) ?: return@mapNotNull null
                Triple(item.optString("id"), item.optString("title", "新的会话"), item.optLong("updated", 0L))
            }
        }
        var renaming by remember { mutableStateOf<String?>(null) }
        var draftName by remember { mutableStateOf("") }
        var deleting by remember { mutableStateOf<String?>(null) }
        // 【副说明要在组合期算】每行的「独立消息历史 / 存有草稿」要读 ChatDraftStore 盘 ——
        //   QzxList 的 DSL lambda 不是 @Composable，所以在这里一次性算好。
        val draftFlags: Map<String, Boolean> = remember(rev) {
            entries.associate { it.first to ChatDraftStore.load(act, personaId, it.first).text.isNotEmpty() }
        }

        QzxPage(
            title = "历史会话",
            subtitle = entries.size.toString() + " 段会话",
            onBack = { PageStack.popIfTopStartsWith(act, PREFIX) },
            backIconRes = Icons.IC_ARROW_LEFT,
        ) {
            QzxList {
                section("actions", flat = true) {
                    item("新建会话", iconRes = Icons.IC_PLUS).arrow().onClick {
                        ChatSessions.createForDoll(act, personaId)
                        rev++
                    }
                }
                section("history") {
                    if (entries.isEmpty()) {
                        state(
                            title = "还没有会话",
                            body = "点上面的「新建会话」开始。",
                            iconRes = Icons.IC_MESSAGE_SQUARE,
                            kind = QzxStateKind.Empty,
                        )
                    } else {
                        // 【富行】旧实现是 ActionRow + 一行两个按钮（重命名 / 删除），
                        //   新系统的 rich 行正好表达「标题 + 一排次要动作」。
                        for (entry in entries) {
                            rich(
                                title = entry.second,
                                desc = if (draftFlags[entry.first] == true) "存有草稿" else "独立消息历史",
                                iconRes = Icons.IC_MESSAGE_SQUARE,
                                onClick = {
                                    ChatSessions.switchTo(act, entry.first)
                                    ChatListScreen.openConv(act, entry.first)
                                },
                                actions = listOf(
                                    QzxRowAction("重命名") {
                                        renaming = entry.first
                                        draftName = entry.second
                                    },
                                    QzxRowAction("删除", destructive = true) {
                                        deleting = entry.first
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }

        // 重命名
        QzxDialog(
            visible = renaming != null,
            title = "重命名会话",
            confirmText = "保存",
            dismissText = "取消",
            onConfirm = {
                ChatSessions.rename(act, renaming!!, draftName)
                renaming = null
                rev++
            },
            onDismiss = { renaming = null },
        ) {
            QzxList {
                section("rename") {
                    input("会话名称", draftName).hint("会话名称").onValueChange { draftName = it }
                }
            }
        }

        // 删除
        QzxDialog(
            visible = deleting != null,
            title = "删除这段会话？",
            message = "只删除此会话的消息，不删除好友、人格、记忆或其他会话。",
            confirmText = "删除",
            dismissText = "取消",
            confirmDestructive = true,
            onConfirm = {
                ChatSessions.delete(act, deleting!!)
                ChatDraftStore.clear(act, personaId, deleting!!)
                deleting = null
                rev++
            },
            onDismiss = { deleting = null },
        )
    }
}
