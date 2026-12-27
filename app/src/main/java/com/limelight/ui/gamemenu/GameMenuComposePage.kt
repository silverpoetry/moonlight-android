package com.limelight.ui.gamemenu

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.Icon as MiIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiIconButton
import top.yukonga.miuix.kmp.basic.Surface as MiSurface
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Compact metrics apply only to stream overlays. Font scale and pointer density stay intact. */
internal object MenuLayout {
    val inset = 12.dp
    val gap = 6.dp
    val target = 48.dp
    val icon = 20.dp
    val corner = 14.dp
    val listPadding = PaddingValues(start = inset, end = inset, bottom = inset)
}

@Composable
internal fun GameMenuComposePage(
    title: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    GamePanel(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().then(if (useMiuix) Modifier.scrollEndHaptic() else Modifier)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 2.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val backLabel = stringResource(R.string.nav_back)
                if (useMiuix) {
                    MiIconButton(onClick = onBack, modifier = Modifier.size(MenuLayout.target)) {
                        MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.ChevronBackward, defaultSize = 22.dp),
                            backLabel)
                    }
                } else {
                    IconButton(onClick = onBack, modifier = Modifier.size(MenuLayout.target)) {
                        Icon(painterResource(R.drawable.ic_m3_arrow_back), backLabel, Modifier.size(22.dp))
                    }
                }
                MenuTitle(title, Modifier.weight(1f))
                action?.invoke()
            }
            content()
        }
    }
}

@Composable
internal fun MenuTitle(title: String, modifier: Modifier = Modifier) {
    if (useMiuix) {
        MiText(title, modifier = modifier, style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp)
    } else {
        Text(title, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun MenuHeaderAction(text: String, onClick: () -> Unit) {
    val color = if (useMiuix) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    Box(
        Modifier.widthIn(max = 96.dp).sizeIn(minWidth = MenuLayout.target, minHeight = MenuLayout.target)
            .clip(RoundedCornerShape(MenuLayout.corner)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        MenuText(text, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun GameMenuList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = MenuLayout.listPadding,
        verticalArrangement = Arrangement.spacedBy(MenuLayout.gap),
        content = content,
    )
}

@Composable
internal fun GamePanel(modifier: Modifier, content: @Composable () -> Unit) {
    val shape = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)
    } else {
        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    }
    if (useMiuix) {
        val styles = MiuixTheme.textStyles
        // Native tabs and drop-downs read their text sizes from the nearest theme.
        MiuixTheme(textStyles = styles.copy(
            headline1 = styles.headline1.copy(fontSize = 14.sp, lineHeight = 20.sp),
            body1 = styles.body1.copy(fontSize = 13.sp, lineHeight = 18.sp),
            body2 = styles.body2.copy(fontSize = 13.sp, lineHeight = 18.sp),
            main = styles.main.copy(fontSize = 14.sp, lineHeight = 20.sp),
        )) {
            MiSurface(modifier = modifier, shape = shape, content = content)
        }
    } else {
        Surface(modifier = modifier, shape = shape, color = MaterialTheme.colorScheme.surfaceContainer, content = content)
    }
}
