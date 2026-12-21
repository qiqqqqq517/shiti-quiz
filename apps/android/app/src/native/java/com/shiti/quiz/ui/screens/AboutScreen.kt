package com.shiti.quiz.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiti.quiz.ui.components.ActionPillButton
import com.shiti.quiz.ui.components.GlassCard
import com.shiti.quiz.ui.components.ShitiHeader
import com.shiti.quiz.ui.theme.ShitiColors
import com.shiti.quiz.ui.theme.ShitiDimens
import com.shiti.quiz.ui.theme.ShitiSpacing

@Composable
fun AboutScreen(
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = ShitiDimens.PageHorizontalPadding,
                vertical = ShitiDimens.PageVerticalPadding
            ),
        verticalArrangement = Arrangement.spacedBy(ShitiSpacing.Md)
    ) {
        ShitiHeader(
            kicker = "关于",
            title = "关于 拾题",
            subtitle = "自导入题库 · 练习 · 考试",
            trailing = {
                ActionPillButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    text = "返回",
                    primary = false,
                    modifier = Modifier.heightIn(min = 40.dp),
                    onClick = onBack
                )
            }
        )

        GlassCard {
            Text(
                text = "项目与本地数据",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "拾题是一个面向本地题库导入、练习、考试、错题复习和学习记录管理的刷题工具。原生安卓版本重点优化移动端操作体验、题库核对和本地数据管理。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = ShitiColors.DividerSubtle)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "开源与数据",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "题库、错题本和学习记录默认保存在本机。发布包不应包含用户本地导入数据。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        GlassCard {
            Text(
                text = "开源许可",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "本应用基于 GPL-3.0 开源项目修改，完整许可证见项目根目录 LICENSE 文件。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
