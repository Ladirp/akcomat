package cz.akcomat.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val basket by vm.basket.collectAsStateWithLifecycle()
    val open = basket.count { !it.checked }
    val pending by cz.akcomat.PendingJoin.link.collectAsStateWithLifecycle()
    pending?.let { link -> JoinDialog(vm, initial = link) { cz.akcomat.PendingJoin.link.value = null; tab = 1 } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Akce") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                    icon = {
                        BadgedBox(badge = { if (open > 0) Badge { Text(open.toString()) } }) {
                            Icon(Icons.Filled.ShoppingCart, null)
                        }
                    }, label = { Text("Košík") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.List, null) }, label = { Text("Přehled") })
            }
        }
    ) { pad ->
        val m = Modifier.padding(pad)
        when (tab) {
            0 -> DealsScreen(vm, m)
            1 -> BasketScreen(vm, m)
            else -> OverviewScreen(vm, m)
        }
    }
}
