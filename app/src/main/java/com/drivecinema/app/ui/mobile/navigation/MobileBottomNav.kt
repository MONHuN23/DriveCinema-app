package com.drivecinema.app.ui.mobile.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drivecinema.app.theme.DcColors
import com.drivecinema.app.theme.DcTheme
import com.drivecinema.app.ui.icons.AppIcons

/** [selectedIcon] is filled; [icon] (outlined where Material has one) marks the tabs that aren't selected. */
enum class MobileTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("Home", AppIcons.HomeOutlined, AppIcons.Home),
    SEARCH("Search", AppIcons.Search, AppIcons.Search),
    LIBRARY("Library", AppIcons.VideoLibraryOutlined, AppIcons.VideoLibrary)
}

/** The phone's bottom bar: the selected tab's filled icon is on a red pill, the others are outlined. */
@Composable
fun MobileBottomNav(
    selectedTab: MobileTab,
    onTabSelected: (MobileTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().background(DcColors.Surface1).windowInsetsPadding(WindowInsets.navigationBars)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DcColors.Surface2))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 66.dp).selectableGroup()) {
            MobileTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onTabSelected(tab) })
                        .testTag("mobile_tab_${tab.name.lowercase()}")
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        Modifier.size(62.dp, 32.dp).background(if (selected) DcColors.Brand else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (selected) tab.selectedIcon else tab.icon,
                            contentDescription = null,
                            tint = if (selected) DcColors.OnBrand else DcColors.Text3,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(tab.label, style = DcTheme.type.label.copy(fontSize = 13.sp, lineHeight = 18.sp), color = if (selected) DcColors.Text1 else DcColors.Text3)
                }
            }
        }
    }
}
