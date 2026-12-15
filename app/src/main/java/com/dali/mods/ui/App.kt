package com.dali.mods.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import com.dali.mods.BuildStep
import com.dali.mods.Candidate
import com.dali.mods.GameInfo
import com.dali.mods.GamesRepo
import com.dali.mods.Installer
import com.dali.mods.LocaleManager
import com.dali.mods.ModBuilder
import com.dali.mods.ModRecord
import com.dali.mods.ModScanner
import com.dali.mods.OptionKind
import com.dali.mods.ScanResult
import com.dali.mods.Selection
import com.dali.mods.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private val MONEY_STEPS = listOf(
    1_000L, 10_000L, 100_000L, 1_000_000L, 10_000_000L, 100_000_000L,
)

private fun formatMoney(v: Long): String =
    "%,d".format(v).replace(',', ' ').replace('\u00A0', ' ')

@Composable
fun Root() {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var lang by remember { mutableStateOf(LocaleManager.getLanguage(ctx)) }
    var showLanguage by remember { mutableStateOf(false) }

    if (lang == null || showLanguage) {
        LanguageScreen(
            canClose = lang != null,
            onClose = { showLanguage = false },
            onPick = { code ->
                LocaleManager.setLanguage(ctx, code)
                lang = code
                showLanguage = false
                activity?.recreate()
            },
        )
        return
    }

    HomeScreen(onChangeLanguage = { showLanguage = true })
}

// ------------------------------------------------------------------ language

@Composable
private fun LanguageScreen(canClose: Boolean, onClose: () -> Unit, onPick: (String) -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(com.dali.mods.R.string.language_title),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(com.dali.mods.R.string.language_subtitle),
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(36.dp))
            BigChoice(stringResource(com.dali.mods.R.string.language_ru)) { onPick("ru") }
            Spacer(Modifier.height(14.dp))
            BigChoice(stringResource(com.dali.mods.R.string.language_hy)) { onPick("hy") }
            if (canClose) {
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = onClose) {
                    Text(stringResource(com.dali.mods.R.string.back))
                }
            }
        }
    }
}

@Composable
private fun BigChoice(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ---------------------------------------------------------------------- home

@Composable
private fun HomeScreen(onChangeLanguage: () -> Unit) {
    val ctx = LocalContext.current
    var games by remember { mutableStateOf<List<GameInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<GameInfo?>(null) }
    var reload by remember { mutableStateOf(0) }
    var records by remember { mutableStateOf(Store.readRecords(ctx)) }

    LaunchedEffect(reload) {
        games = null
        records = Store.readRecords(ctx)
        games = GamesRepo.loadGames(ctx)
    }

    val current = selected
    if (current != null) {
        GameScreen(
            game = current,
            record = records[current.pkg],
            onBack = {
                selected = null
                reload++
            },
        )
        return
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dali Mods",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(com.dali.mods.R.string.games_title),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onChangeLanguage) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { reload++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(com.dali.mods.R.string.refresh), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                placeholder = { Text(stringResource(com.dali.mods.R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )

            val list = games
            if (list == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                val filtered = list.filter { it.label.contains(query, ignoreCase = true) }
                if (filtered.isEmpty()) {
                    EmptyState()
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.pkg }) { game ->
                            GameRow(
                                game = game,
                                record = records[game.pkg],
                                onClick = { selected = game },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text(
                text = stringResource(com.dali.mods.R.string.no_games),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(com.dali.mods.R.string.no_games_hint),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GameRow(game: GameInfo, record: ModRecord?, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = game.icon
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = game.label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = game.versionName,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (record != null) {
                val updated = record.versionCode != game.versionCode
                Badge(
                    text = stringResource(
                        if (updated) com.dali.mods.R.string.badge_update
                        else com.dali.mods.R.string.badge_modded,
                    ),
                    color = if (updated) Color(0xFFFFB020) else MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.15f),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

// ---------------------------------------------------------------------- game

@Composable
private fun GameScreen(game: GameInfo, record: ModRecord?, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var scanning by remember { mutableStateOf(true) }
    var scanStage by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<ScanResult?>(null) }

    var moneyIndex by remember { mutableStateOf(2) }
    var money by remember { mutableStateOf<Long?>(null) }
    var health by remember { mutableStateOf(false) }
    var damage by remember { mutableStateOf(false) }

    var showConfirm by remember { mutableStateOf(false) }
    var building by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<BuildStep?>(null) }
    var builtApk by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needPermission by remember { mutableStateOf(false) }
    var apkToInstall by remember { mutableStateOf<File?>(null) }

    val uninstallLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        apkToInstall?.let { apk ->
            runCatching { ctx.startActivity(Installer.installIntent(ctx, apk)) }
        }
    }

    LaunchedEffect(game.pkg) {
        scanning = true
        scanStage = 0
        delay(150)
        scanStage = 1
        val scanned = ModScanner.scan(game.apkPath, MONEY_STEPS[moneyIndex])
        result = scanned
        if (record != null) {
            val sameVersion = record.versionCode == game.versionCode
            val stillFits = !sameVersion &&
                ModBuilder.patchesStillApply(game.apkPath, record.patches)
            if (sameVersion || stillFits) {
                val restoredMoney = record.money
                    ?.takeIf { scanned.foundKinds.contains(OptionKind.MONEY) }
                money = restoredMoney
                if (restoredMoney != null) {
                    val idx = MONEY_STEPS.indexOf(restoredMoney)
                    if (idx >= 0) moneyIndex = idx
                }
                health = record.health && scanned.foundKinds.contains(OptionKind.HEALTH)
                damage = record.damage && scanned.foundKinds.contains(OptionKind.DAMAGE)
            }
        }
        scanning = false
    }

    fun startInstall(apk: File) {
        if (!Installer.hasInstallPermission(ctx)) {
            needPermission = true
            return
        }
        val installed = GamesRepo.isInstalled(ctx, game.pkg)
        if (installed && !Installer.signedByUs(ctx, game.pkg)) {
            apkToInstall = apk
            runCatching { uninstallLauncher.launch(Installer.uninstallIntent(game.pkg)) }
                .onFailure { ctx.startActivity(Installer.installIntent(ctx, apk)) }
        } else {
            runCatching { ctx.startActivity(Installer.installIntent(ctx, apk)) }
        }
    }

    fun startBuild() {
        val scan = result ?: return
        showConfirm = false
        building = true
        error = null
        scope.launch {
            runCatching {
                val effective = scan.candidates.map {
                    if (it.kind == OptionKind.MONEY) it.withMoney(money ?: 100_000) else it
                }
                ModBuilder.build(
                    ctx = ctx,
                    game = game,
                    selection = Selection(money, health, damage),
                    candidates = effective,
                ) { step = it }
            }.onSuccess { apk ->
                builtApk = apk
                startInstall(apk)
            }.onFailure {
                error = it.message ?: "error"
            }
            building = false
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 20.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(com.dali.mods.R.string.back), tint = MaterialTheme.colorScheme.onSurface)
                }
                val icon = game.icon
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = game.label,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            when {
                game.isSplit -> Notice(stringResource(com.dali.mods.R.string.split_unsupported))
                scanning -> ScanningView(scanStage)
                building -> BuildingView(step)
                builtApk != null -> DoneView(
                    onPlay = {
                        GamesRepo.launchIntent(ctx, game.pkg)?.let { runCatching { ctx.startActivity(it) } }
                    },
                    onClose = onBack,
                )
                error != null -> FailedView(onRetry = { error = null })
                result != null && result!!.candidates.isEmpty() ->
                    Notice(stringResource(com.dali.mods.R.string.scan_nothing))
                result != null -> OptionsView(
                    result = result!!,
                    moneyIndex = moneyIndex,
                    money = money,
                    health = health,
                    damage = damage,
                    onMoneyIndex = { idx ->
                        moneyIndex = idx.coerceIn(0, MONEY_STEPS.lastIndex)
                        if (money != null) money = MONEY_STEPS[moneyIndex]
                    },
                    onMoney = { money = if (money == null) MONEY_STEPS[moneyIndex] else null },
                    onHealth = { health = !health },
                    onDamage = { damage = !damage },
                    onMakeMod = {
                        if (money == null && !health && !damage) return@OptionsView
                        showConfirm = true
                    },
                )
            }
        }
    }

    if (showConfirm) {
        val replaceWarning = GamesRepo.isInstalled(ctx, game.pkg) && !Installer.signedByUs(ctx, game.pkg)
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(com.dali.mods.R.string.confirm_title)) },
            text = if (replaceWarning) {
                { Text(stringResource(com.dali.mods.R.string.confirm_replace)) }
            } else null,
            confirmButton = {
                TextButton(onClick = { startBuild() }) {
                    Text(stringResource(com.dali.mods.R.string.confirm_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(stringResource(com.dali.mods.R.string.confirm_no))
                }
            },
        )
    }

    if (needPermission) {
        AlertDialog(
            onDismissRequest = { needPermission = false },
            title = { Text(stringResource(com.dali.mods.R.string.install_unknown)) },
            confirmButton = {
                TextButton(onClick = {
                    needPermission = false
                    Installer.openInstallPermissionSettings(ctx)
                }) { Text(stringResource(com.dali.mods.R.string.open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { needPermission = false }) {
                    Text(stringResource(com.dali.mods.R.string.close))
                }
            },
        )
    }
}

private fun Candidate.withMoney(amount: Long): Candidate =
    copy(newText = oldText.replace(Regex("\\d+$"), amount.toString()))

// ------------------------------------------------------------- game subviews

@Composable
private fun ScanningView(stage: Int) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(
                if (stage == 0) com.dali.mods.R.string.scanning
                else com.dali.mods.R.string.scanning_search,
            ),
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BuildingView(step: BuildStep?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        val text = when (step) {
            BuildStep.PREPARE -> com.dali.mods.R.string.build_prepare
            BuildStep.PATCH -> com.dali.mods.R.string.build_patch
            BuildStep.PACK -> com.dali.mods.R.string.build_pack
            BuildStep.SIGN -> com.dali.mods.R.string.build_sign
            null -> com.dali.mods.R.string.build_prepare
        }
        Text(stringResource(text), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DoneView(onPlay: () -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(com.dali.mods.R.string.build_done),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onPlay,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(com.dali.mods.R.string.play), fontSize = 17.sp)
        }
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onClose) {
            Text(stringResource(com.dali.mods.R.string.close))
        }
    }
}

@Composable
private fun FailedView(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(com.dali.mods.R.string.build_failed),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(com.dali.mods.R.string.build_failed_hint),
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRetry, shape = RoundedCornerShape(14.dp)) {
            Text(stringResource(com.dali.mods.R.string.refresh))
        }
    }
}

@Composable
private fun Notice(text: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OptionsView(
    result: ScanResult,
    moneyIndex: Int,
    money: Long?,
    health: Boolean,
    damage: Boolean,
    onMoneyIndex: (Int) -> Unit,
    onMoney: () -> Unit,
    onHealth: () -> Unit,
    onDamage: () -> Unit,
    onMakeMod: () -> Unit,
) {
    val kinds = result.foundKinds
    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (kinds.contains(OptionKind.MONEY)) {
                item {
                    OptionCard(
                        title = stringResource(com.dali.mods.R.string.opt_money),
                        description = stringResource(
                            com.dali.mods.R.string.opt_money_desc,
                            formatMoney(MONEY_STEPS[moneyIndex]),
                        ),
                        checked = money != null,
                        onChecked = onMoney,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StepButton(Icons.Filled.Remove, enabled = moneyIndex > 0) {
                                onMoneyIndex(moneyIndex - 1)
                            }
                            Text(
                                text = formatMoney(MONEY_STEPS[moneyIndex]),
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            StepButton(Icons.Filled.Add, enabled = moneyIndex < MONEY_STEPS.lastIndex) {
                                onMoneyIndex(moneyIndex + 1)
                            }
                        }
                    }
                }
            }
            if (kinds.contains(OptionKind.HEALTH)) {
                item {
                    OptionCard(
                        title = stringResource(com.dali.mods.R.string.opt_health),
                        description = stringResource(com.dali.mods.R.string.opt_health_desc),
                        checked = health,
                        onChecked = onHealth,
                    )
                }
            }
            if (kinds.contains(OptionKind.DAMAGE)) {
                item {
                    OptionCard(
                        title = stringResource(com.dali.mods.R.string.opt_damage),
                        description = stringResource(com.dali.mods.R.string.opt_damage_desc),
                        checked = damage,
                        onChecked = onDamage,
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(20.dp)) {
            val active = money != null || health || damage
            Button(
                onClick = onMakeMod,
                enabled = active,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = stringResource(
                        if (active) com.dali.mods.R.string.make_mod
                        else com.dali.mods.R.string.choose_first,
                    ),
                    fontSize = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OptionCard(
    title: String,
    description: String,
    checked: Boolean,
    onChecked: () -> Unit,
    extra: @Composable (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = description,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = checked, onCheckedChange = { onChecked() })
            }
            if (extra != null && checked) {
                Spacer(Modifier.height(8.dp))
                extra()
            }
        }
    }
}
