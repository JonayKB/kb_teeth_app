package com.jonaykb.kbteeth.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.plural
import com.jonaykb.kbteeth.str
import com.jonaykb.kbteeth.qr.QrCodes
import com.jonaykb.kbteeth.social.Api
import com.jonaykb.kbteeth.social.ApiError
import com.jonaykb.kbteeth.social.BoardEntry
import com.jonaykb.kbteeth.social.Challenge
import com.jonaykb.kbteeth.social.FeedItem
import com.jonaykb.kbteeth.social.Friend
import com.jonaykb.kbteeth.social.Group
import com.jonaykb.kbteeth.social.Social
import kotlinx.coroutines.launch

/** Lanza una acción contra el servidor que devuelve un mensaje de éxito (o null). */
private typealias Run = (suspend () -> String?) -> Unit

private val SECTIONS get() = listOf(
    str(R.string.social_tab_ranking), str(R.string.social_tab_challenges), str(R.string.social_tab_groups), str(R.string.social_tab_feed),
)

/** Resultado de cargar algo del servidor. */
private data class Loaded<T>(val value: T? = null, val error: String? = null, val loading: Boolean = true)

/**
 * Carga [block] al entrar y cada vez que cambie alguna clave o se llame a la función devuelta.
 * Si la sesión ya no vale, [onSignedOut].
 */
@Composable
private fun <T> rememberLoad(vararg keys: Any?, onSignedOut: () -> Unit, block: suspend () -> T): Pair<Loaded<T>, () -> Unit> {
    var tick by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(Loaded<T>()) }
    LaunchedEffect(*keys, tick) {
        state = state.copy(loading = true)
        state = try {
            Loaded(block(), null, false)
        } catch (e: ApiError) {
            if (e.code == 401) onSignedOut()
            Loaded(state.value, e.message, false)
        }
    }
    return state to { tick++ }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun share(context: Context, text: String) {
    context.startActivity(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
    )
}

@Composable
fun SocialScreen(version: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = Store(context)
    val p = Kb.colors
    val scope = rememberCoroutineScope()
    // Un solo estado (no uno nuevo por cada version): el resultado de Google llega justo antes de
    // onResume, que sube version, y entrar debe poder actualizarlo después.
    var signedIn by remember { mutableStateOf(Social.signedIn(store)) }
    LaunchedEffect(version) { signedIn = Social.signedIn(store) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    /** Mensaje tras una acción: texto y si fue bien. */
    var notice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf(false) }
    /** Sube para volver a cargar la sección (p. ej. tras añadir un amigo desde un QR). */
    var bump by remember { mutableIntStateOf(0) }

    /** Hace algo contra el servidor; enseña el mensaje que devuelve, o el error si falla. */
    val run: Run = { action ->
        scope.launch {
            busy = true
            notice = null
            try {
                notice = action()?.let { it to true }
            } catch (e: ApiError) {
                notice = (e.message ?: str(R.string.common_error)) to false
            }
            busy = false
            signedIn = Social.signedIn(store)
        }
    }
    val signedOut = { signedIn = false }
    val googlePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        run {
            val activity = context.activity() ?: throw ApiError(0, str(R.string.social_google_open_failed))
            Social.finishSignIn(activity, result.data)
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow(if (signedIn) store.socialName.ifBlank { str(R.string.social_eyebrow) } else str(R.string.social_eyebrow))
                Text(str(R.string.social_title), style = MaterialTheme.typography.headlineLarge, color = p.ink)
            }
            if (signedIn) GhostButton(str(R.string.social_account), { account = true })
        }

        when {
            !Api.configured -> Panel {
                SectionTitle(Glyphs.People, str(R.string.social_unavailable_title))
                Text(
                    str(R.string.social_unavailable_text),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            }
            !signedIn -> {
                SignInPanel(busy) {
                    run {
                        val request = IntentSenderRequest.Builder(Social.signInIntent(context)).build()
                        googlePicker.launch(request)
                        null
                    }
                }
                notice?.let { (text, ok) -> Text(text, style = MaterialTheme.typography.labelLarge, color = if (ok) p.accent else p.warn) }
                Social.pendingFriend?.let {
                    Text(
                        str(R.string.social_invited_signed_out, it.chunked(4).joinToString(" ")),
                        style = MaterialTheme.typography.bodyMedium, color = p.muted,
                    )
                }
            }
            else -> {
                Segmented(SECTIONS, section, { section = it; notice = null })
                notice?.let { (text, ok) -> Text(text, style = MaterialTheme.typography.labelLarge, color = if (ok) p.accent else p.warn) }
                // Enlace o QR de invitación: el código queda puesto y solo falta confirmarlo.
                Social.pendingFriend?.let { invite ->
                    LaunchedEffect(invite) { section = 0 }
                    InviteCard(
                        invite,
                        onAdd = {
                            run {
                                val f = Social.addFriend(context, invite)
                                Social.pendingFriend = null
                                bump++
                                str(R.string.social_friend_added, f.name)
                            }
                        },
                        onDismiss = { Social.pendingFriend = null },
                    )
                }
                val key = version to bump
                when (section) {
                    0 -> BoardSection(key, run, signedOut)
                    1 -> ChallengesSection(key, run, signedOut)
                    2 -> GroupsSection(key, run, signedOut)
                    else -> FeedSection(key, signedOut)
                }
            }
        }
        BottomBarSpace()
    }

    if (account) AccountDialog(store, onDismiss = { account = false }, run = run)
}

@Composable
private fun SignInPanel(busy: Boolean, onSignIn: () -> Unit) {
    val p = Kb.colors
    Panel(padding = 22.dp) {
        Podium()
        Spacer(Modifier.height(4.dp))
        Text(str(R.string.signin_title), style = MaterialTheme.typography.headlineSmall, color = p.ink)
        Text(
            str(R.string.signin_text),
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Spacer(Modifier.height(2.dp))
        Perk(Glyphs.Trophy, p.accent, str(R.string.perk_ranking), str(R.string.perk_ranking_text))
        Perk(Glyphs.Flame, p.warn, str(R.string.perk_groups), str(R.string.perk_groups_text))
        Perk(Glyphs.People, p.night, str(R.string.perk_challenges), str(R.string.perk_challenges_text))
        Perk(Glyphs.Archive, p.noon, str(R.string.perk_backup), str(R.string.perk_backup_text))
        Spacer(Modifier.height(4.dp))
        KbButton(
            if (busy) str(R.string.signin_busy) else str(R.string.signin_button), onSignIn, Modifier.fillMaxWidth(),
            color = p.accent, contentColor = p.onAccent, enabled = !busy,
        )
        Text(
            str(R.string.signin_privacy),
            style = MaterialTheme.typography.bodySmall, color = p.muted,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Podio de tres amigos con el trofeo encima del primero. */
@Composable
private fun Podium() {
    val p = Kb.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surfaceAlt)
            .padding(start = 22.dp, end = 22.dp, top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        PodiumStep("A", 2, 62.dp, p.night, Modifier.weight(1f))
        PodiumStep(str(R.string.podium_you), 1, 92.dp, p.accent, Modifier.weight(1f), crown = true)
        PodiumStep("L", 3, 44.dp, p.warn, Modifier.weight(1f))
    }
}

@Composable
private fun PodiumStep(name: String, rank: Int, height: Dp, color: Color, modifier: Modifier, crown: Boolean = false) {
    val p = Kb.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (crown) Icon(Glyphs.Trophy, null, tint = p.noon, modifier = Modifier.size(26.dp))
        Box(
            Modifier.size(if (crown) 46.dp else 38.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge, color = color)
        }
        Box(
            Modifier.fillMaxWidth().height(height)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(if (crown) p.accent else p.surface),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                "$rank", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.titleLarge, color = if (crown) p.onAccent else p.muted,
            )
        }
    }
}

@Composable
private fun Perk(glyph: ImageVector, tint: Color, title: String, text: String) {
    val p = Kb.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GlyphBadge(glyph, tint, size = 42.dp)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = p.ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
}

// ---------- Clasificación ----------

@Composable
private fun BoardSection(version: Any, run: Run, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val store = Store(context)
    val p = Kb.colors
    var month by rememberSaveable { mutableStateOf(false) }
    val (board, reload) = rememberLoad(version, month, onSignedOut = onSignedOut) { Social.board(context, month) }
    var selected by remember { mutableStateOf<BoardEntry?>(null) }
    var leagueOf by remember { mutableStateOf<BoardEntry?>(null) }
    var code by remember { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }

    Segmented(listOf(str(R.string.board_week), str(R.string.board_month)), if (month) 1 else 0, { month = it == 1 })
    Panel {
        val entries = board.value.orEmpty()
        when {
            board.value == null && board.loading -> Text(str(R.string.common_loading), color = p.muted)
            board.value == null -> Text(board.error ?: "", color = p.warn)
            else -> entries.forEachIndexed { i, e ->
                if (i > 0) Hairline()
                BoardRow(i + 1, e, onLeague = { leagueOf = e }) { if (!e.me) selected = e }
            }
        }
        if (board.value != null && entries.size <= 1) {
            // Aún sin amigos: puestos vacíos y lo que vale cada cosa.
            listOf(2, 3).forEach { rank ->
                Hairline()
                EmptyBoardRow(rank)
            }
            Spacer(Modifier.height(4.dp))
            Eyebrow(str(R.string.board_how_scored))
            ScoreChips()
        }
    }

    Panel {
        SectionTitle(Glyphs.People, str(R.string.friends_add_title))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(str(R.string.friends_your_code))
                Text(
                    store.socialCode.chunked(4).joinToString(" "),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace), color = p.ink,
                )
            }
            KbButton(str(R.string.common_share), {
                share(context, str(R.string.friends_share_text, QrCodes.friendContent(store.socialCode)))
            })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton(str(R.string.friends_show_qr), { showQr = true }, Modifier.weight(1f))
            GhostButton(str(R.string.friends_scan_qr), {
                val activity = context.activity() ?: return@GhostButton
                QrCodes.scan(
                    activity,
                    onResult = { text ->
                        if (text == null) return@scan
                        val friend = QrCodes.readFriendCode(text)
                        if (friend == null) run { throw ApiError(0, str(R.string.friends_bad_qr)) }
                        else run { str(R.string.social_friend_added, Social.addFriend(context, friend).name).also { reload() } }
                    },
                    onError = { msg -> run { throw ApiError(0, msg) } },
                )
            }, Modifier.weight(1f))
        }
        Hairline()
        CodeField(code, { code = it }, str(R.string.friends_code_field))
        KbButton(str(R.string.common_add), {
            run {
                val f = Social.addFriend(context, code)
                code = ""
                reload()
                str(R.string.social_friend_added, f.name)
            }
        }, enabled = code.isNotBlank())
    }

    if (showQr) {
        AlertDialog(
            onDismissRequest = { showQr = false },
            containerColor = p.surface,
            title = { Text(str(R.string.friends_qr_title), style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImage(QrCodes.friendContent(store.socialCode), Modifier.fillMaxWidth())
                    Text(
                        str(R.string.friends_qr_text),
                        style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text(str(R.string.common_close), color = p.muted) } },
        )
    }

    leagueOf?.let { e -> LeagueDialog(e) { leagueOf = null } }

    selected?.let { e ->
        AlertDialog(
            onDismissRequest = { selected = null },
            containerColor = p.surface,
            title = { Text(e.name, style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (e.nudgeable) {
                        KbButton(str(R.string.friend_nudge), {
                            selected = null
                            run { Social.nudge(context, e.id); reload(); str(R.string.friend_nudged, e.name) }
                        }, Modifier.fillMaxWidth(), glyph = Glyphs.Bell)
                    }
                    KbButton(str(R.string.friend_challenge), {
                        selected = null
                        run { Social.challenge(context, e.id); str(R.string.friend_challenge_sent) }
                    }, Modifier.fillMaxWidth(), color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Trophy)
                    GhostButton(str(R.string.friend_remove), {
                        selected = null
                        run { Social.removeFriend(context, e.id); reload(); null }
                    }, Modifier.fillMaxWidth(), color = p.warn)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(str(R.string.common_close), color = p.muted) } },
        )
    }
}

@Composable
private fun BoardRow(rank: Int, e: BoardEntry, onLeague: () -> Unit, onClick: () -> Unit) {
    val p = Kb.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = !e.me, onClick = onClick)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(if (rank == 1) p.accent else p.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            Text("$rank", style = MaterialTheme.typography.labelLarge, color = if (rank == 1) p.onAccent else p.ink)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (e.me) str(R.string.name_you, e.name) else e.name, style = MaterialTheme.typography.bodyLarge, color = p.ink)
                LeagueChip(e.league, onLeague)
            }
            val parts = buildList {
                add(str(R.string.board_today, e.today.coerceAtMost(e.goal), e.goal))
                if (e.streak > 0) add(str(R.string.board_streak, e.streak))
                if (e.lastBrushAt > 0) add(str(R.string.board_last, shortWhen(e.lastBrushAt)))
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${e.points}", style = MaterialTheme.typography.titleLarge, color = p.ink)
            Text(plural(R.plurals.points_label, e.points), style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
}

@Composable
private fun EmptyBoardRow(rank: Int) {
    val p = Kb.colors
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).border(1.5.dp, p.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$rank", style = MaterialTheme.typography.labelLarge, color = p.muted)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(str(R.string.board_waiting), style = MaterialTheme.typography.bodyLarge, color = p.muted)
            Box(Modifier.width(96.dp).height(8.dp).clip(CircleShape).background(p.surfaceAlt))
        }
        Text("0", style = MaterialTheme.typography.titleLarge, color = p.line)
    }
}

/** Lo que suma cada cosa (con 2 lavados al día; con otra meta se reparte igual). */
@Composable
private fun ScoreChips() {
    val p = Kb.colors
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(Glyphs.Check, str(R.string.score_brush), "+10"),
            Triple(Glyphs.Timer, str(R.string.score_timer), "+2"),
            Triple(Glyphs.Flame, str(R.string.score_day), "+5"),
        ).forEach { (glyph, label, pts) ->
            Row(
                Modifier.clip(CircleShape).background(p.surfaceAlt).padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(glyph, null, tint = p.muted, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.bodySmall, color = p.ink)
                Text(pts, style = MaterialTheme.typography.labelLarge, color = p.accent)
            }
        }
    }
}

/** Las ligas del mes, de la más alta a la más baja, con el porcentaje de días completos que pide cada una. */
private enum class League(val key: String, private val labelRes: Int, val min: Int, private val textRes: Int) {
    DIAMOND("diamond", R.string.league_diamond, 95, R.string.league_diamond_text),
    GOLD("gold", R.string.league_gold, 80, R.string.league_gold_text),
    SILVER("silver", R.string.league_silver, 50, R.string.league_silver_text),
    BRONZE("bronze", R.string.league_bronze, 0, R.string.league_bronze_text),
    ;

    val label: String get() = str(labelRes)
    val text: String get() = str(textRes)

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: BRONZE
    }
}

@Composable
private fun leagueColor(l: League): Color {
    val p = Kb.colors
    return when (l) {
        League.DIAMOND -> p.accent
        League.GOLD -> p.noon
        League.SILVER -> p.muted
        League.BRONZE -> p.warn
    }
}

@Composable
private fun LeagueChip(league: String, onClick: () -> Unit) {
    val l = League.of(league)
    val color = leagueColor(l)
    Text(
        l.label,
        Modifier.clip(CircleShape).clickable(onClick = onClick).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = color,
    )
}

/**
 * Medalla de cada liga: un disco con la cinta arriba y, dentro, tantos galones como nivel
 * (Bronce 1, Plata 2, Oro 3) hacia arriba; Diamante lleva una gema.
 */
@Composable
private fun LeagueMedal(l: League, size: Dp, lit: Boolean = true) {
    val color = leagueColor(l).let { if (lit) it else it.copy(alpha = 0.45f) }
    val p = Kb.colors
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width
        val c = androidx.compose.ui.geometry.Offset(w / 2, w * 0.56f)
        val r = w * 0.38f
        // Cinta
        val ribbon = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.30f, 0f); lineTo(w * 0.44f, 0f); lineTo(w * 0.56f, w * 0.26f); lineTo(w * 0.42f, w * 0.26f); close()
            moveTo(w * 0.70f, 0f); lineTo(w * 0.56f, 0f); lineTo(w * 0.44f, w * 0.26f); lineTo(w * 0.58f, w * 0.26f); close()
        }
        drawPath(ribbon, color.copy(alpha = 0.55f))
        drawCircle(color.copy(alpha = 0.18f), r, c)
        drawCircle(color, r, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
        drawCircle(color.copy(alpha = 0.35f), r * 0.78f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.015f))
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            w * 0.055f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        if (l == League.DIAMOND) {
            val gem = androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x - r * 0.48f, c.y - r * 0.16f); lineTo(c.x - r * 0.24f, c.y - r * 0.42f)
                lineTo(c.x + r * 0.24f, c.y - r * 0.42f); lineTo(c.x + r * 0.48f, c.y - r * 0.16f)
                lineTo(c.x, c.y + r * 0.46f); close()
            }
            drawPath(gem, color)
            val facets = androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x - r * 0.48f, c.y - r * 0.16f); lineTo(c.x + r * 0.48f, c.y - r * 0.16f)
                moveTo(c.x - r * 0.12f, c.y - r * 0.16f); lineTo(c.x, c.y + r * 0.46f); lineTo(c.x + r * 0.12f, c.y - r * 0.16f)
            }
            drawPath(facets, p.surface, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.025f))
        } else {
            val n = when (l) { League.GOLD -> 3; League.SILVER -> 2; else -> 1 }
            val gap = r * 0.3f
            val top = c.y - gap * (n - 1) / 2 - r * 0.12f
            repeat(n) { i ->
                val y = top + gap * i
                val chevron = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x - r * 0.4f, y + r * 0.26f); lineTo(c.x, y); lineTo(c.x + r * 0.4f, y + r * 0.26f)
                }
                drawPath(chevron, color, style = stroke)
            }
        }
    }
}

/** Qué son las ligas y cómo se sube: la escalera de las cuatro, con la de [e] marcada. */
@Composable
private fun LeagueDialog(e: BoardEntry, onDismiss: () -> Unit) {
    val p = Kb.colors
    val current = League.of(e.league)
    val color = leagueColor(current)
    val next = League.entries.getOrNull(current.ordinal - 1)
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(p.surface)
                .verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Cabecera: la liga de quien se ha tocado, en grande.
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(color.copy(alpha = 0.12f))
                    .padding(vertical = 18.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LeagueMedal(current, 76.dp)
                Eyebrow(if (e.me) str(R.string.league_you_month) else str(R.string.league_of, e.name), color = color)
                Text(current.label, style = MaterialTheme.typography.headlineMedium, color = p.ink)
                Text(
                    if (next == null) str(R.string.league_top)
                    else str(R.string.league_next, next.label, next.min),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
                )
            }

            Text(str(R.string.league_how), style = MaterialTheme.typography.titleMedium, color = p.ink)
            Text(
                str(R.string.league_how_text),
                style = MaterialTheme.typography.bodyMedium, color = p.muted,
            )

            // Escalera de ligas.
            Column {
                League.entries.forEachIndexed { i, l ->
                    val here = l == current
                    val c = leagueColor(l)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(if (here) c.copy(alpha = 0.12f) else Color.Transparent)
                            .then(if (here) Modifier.border(1.5.dp, c.copy(alpha = 0.5f), RoundedCornerShape(20.dp)) else Modifier)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LeagueMedal(l, 44.dp, lit = here || l.ordinal > current.ordinal)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(l.label, style = MaterialTheme.typography.titleSmall, color = p.ink)
                                if (here) {
                                    Text(
                                        if (e.me) str(R.string.common_you) else e.name,
                                        Modifier.clip(CircleShape).background(c).padding(horizontal = 8.dp, vertical = 1.dp),
                                        style = MaterialTheme.typography.labelSmall, color = p.surface,
                                    )
                                }
                            }
                            Text(l.text, style = MaterialTheme.typography.bodySmall, color = p.muted)
                        }
                        Text(
                            if (l.min == 0) str(R.string.league_below) else str(R.string.league_min, l.min),
                            style = MaterialTheme.typography.labelLarge, color = c,
                        )
                    }
                    if (i < League.entries.lastIndex) {
                        Box(Modifier.padding(start = 33.dp).width(2.dp).height(8.dp).background(p.line))
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.surfaceAlt).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(str(R.string.league_notes), style = MaterialTheme.typography.titleSmall, color = p.ink)
                listOf(
                    str(R.string.league_note_today),
                    str(R.string.league_note_late),
                    str(R.string.league_note_joker),
                ).forEach {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(p.muted))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
            }

            KbButton(str(R.string.common_got_it), onDismiss, Modifier.fillMaxWidth(), color = p.accent, contentColor = p.onAccent)
        }
    }
}

// ---------- Retos ----------

@Composable
private fun ChallengesSection(version: Any, run: Run, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val (list, reload) = rememberLoad(version, onSignedOut = onSignedOut) { Social.challenges(context) }
    var picking by remember { mutableStateOf(false) }

    Panel {
        SectionTitle(Glyphs.Trophy, str(R.string.perk_challenges))
        Text(
            str(R.string.challenges_text),
            style = MaterialTheme.typography.bodySmall, color = p.muted,
        )
        KbButton(str(R.string.challenges_new), { picking = true }, color = p.accent, contentColor = p.onAccent)
    }
    when {
        list.value == null && list.loading -> Text(str(R.string.common_loading), color = p.muted)
        list.value == null -> Text(list.error ?: "", color = p.warn)
        list.value.isNullOrEmpty() -> Text(str(R.string.challenges_empty), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        else -> list.value!!.forEach { c -> ChallengeCard(c, run, reload) }
    }

    if (picking) {
        val (friends, _) = rememberLoad(Unit, onSignedOut = onSignedOut) { Social.friends(context) }
        FriendPicker(friends.value, onDismiss = { picking = false }) { f ->
            picking = false
            run { Social.challenge(context, f.id); reload(); str(R.string.challenge_sent_to, f.name) }
        }
    }
}

@Composable
private fun ChallengeCard(c: Challenge, run: Run, reload: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    Panel {
        Eyebrow(
            when (c.status) {
                "pending" -> if (c.incoming) str(R.string.challenge_incoming) else str(R.string.challenge_waiting)
                "active" -> if (c.daysLeft > 7) str(R.string.challenge_starts_tomorrow) else plural(R.plurals.challenge_days_left, c.daysLeft)
                else -> when (c.result) {
                    "won" -> str(R.string.challenge_won)
                    "lost" -> str(R.string.challenge_lost)
                    else -> str(R.string.challenge_tie)
                }
            },
            color = if (c.result == "won") p.accent else p.muted,
        )
        Text(str(R.string.challenge_vs, c.opponent.name), style = MaterialTheme.typography.titleLarge, color = p.ink)
        if (c.status != "pending") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ScoreSide(str(R.string.common_you), c.myDays, c.myPoints, Modifier.weight(1f), lead = c.myDays > c.theirDays)
                Text("vs", style = MaterialTheme.typography.titleMedium, color = p.muted)
                ScoreSide(c.opponent.name, c.theirDays, c.theirPoints, Modifier.weight(1f), lead = c.theirDays > c.myDays)
            }
        }
        if (c.status == "pending") {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.incoming) {
                    KbButton(str(R.string.challenge_accept), { run { Social.answer(context, c.id, true); reload(); str(R.string.challenge_accepted) } }, color = p.accent, contentColor = p.onAccent)
                    GhostButton(str(R.string.challenge_decline), { run { Social.answer(context, c.id, false); reload(); null } })
                } else {
                    GhostButton(str(R.string.common_cancel), { run { Social.answer(context, c.id, false); reload(); null } })
                }
            }
        }
    }
}

@Composable
private fun ScoreSide(name: String, days: Int, points: Int, modifier: Modifier, lead: Boolean) {
    val p = Kb.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$days", style = MaterialTheme.typography.displaySmall, color = if (lead) p.accent else p.ink)
        Text(str(R.string.challenge_side_pts, name, points), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FriendPicker(friends: List<Friend>?, onDismiss: () -> Unit, onPick: (Friend) -> Unit) {
    val p = Kb.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(str(R.string.challenge_pick_title), style = MaterialTheme.typography.headlineSmall, color = p.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    friends == null -> Text(str(R.string.common_loading), color = p.muted)
                    friends.isEmpty() -> Text(str(R.string.challenge_pick_empty), color = p.muted)
                    else -> friends.forEach { f ->
                        Text(
                            f.name,
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(f) }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            style = MaterialTheme.typography.bodyLarge, color = p.ink,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.common_cancel), color = p.muted) } },
    )
}

// ---------- Grupos ----------

@Composable
private fun GroupsSection(version: Any, run: Run, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val (groups, reload) = rememberLoad(version, onSignedOut = onSignedOut) { Social.groups(context) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    when {
        groups.value == null && groups.loading -> Text(str(R.string.common_loading), color = p.muted)
        groups.value == null -> Text(groups.error ?: "", color = p.warn)
        groups.value.isNullOrEmpty() -> Text(
            str(R.string.groups_text),
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        else -> groups.value!!.forEach { g -> GroupCard(g, run, reload) }
    }

    Panel {
        SectionTitle(Glyphs.People, str(R.string.groups_new))
        CodeField(name, { name = it }, str(R.string.groups_name_field), code = false)
        KbButton(str(R.string.groups_create), { run { Social.createGroup(context, name); name = ""; reload(); str(R.string.groups_created) } }, enabled = name.isNotBlank())
        Hairline()
        CodeField(code, { code = it }, str(R.string.groups_code_field))
        KbButton(str(R.string.groups_join), { run { Social.joinGroup(context, code); code = ""; reload(); str(R.string.groups_joined) } }, enabled = code.isNotBlank())
    }
}

@Composable
private fun GroupCard(g: Group, run: Run, reload: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(str(R.string.groups_streak))
                Text(g.name, style = MaterialTheme.typography.titleLarge, color = p.ink)
            }
            Icon(Glyphs.Flame, null, tint = if (g.streak > 0) p.accent else p.muted, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(4.dp))
            Text("${g.streak}", style = MaterialTheme.typography.headlineSmall, color = p.ink)
        }
        g.members.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(if (m.done) p.accent else p.surfaceAlt),
                    contentAlignment = Alignment.Center,
                ) {
                    if (m.done) Icon(Glyphs.Check, null, tint = p.onAccent, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(if (m.me) str(R.string.name_you, m.name) else m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = p.ink)
                Text("${m.today.coerceAtMost(m.goal)}/${m.goal}", style = MaterialTheme.typography.labelLarge, color = p.muted)
            }
        }
        Hairline()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                g.code.chunked(4).joinToString(" "), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace), color = p.ink,
            )
            GhostButton(str(R.string.groups_invite), {
                share(context, str(R.string.groups_share_text, g.name, g.code))
            })
            GhostButton(str(R.string.groups_leave), { run { Social.leaveGroup(context, g.id); reload(); null } }, color = p.warn)
        }
    }
}

// ---------- Feed ----------

@Composable
private fun FeedSection(version: Any, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val (feed, _) = rememberLoad(version, onSignedOut = onSignedOut) { Social.feed(context) }
    Panel {
        when {
            feed.value == null && feed.loading -> Text(str(R.string.common_loading), color = p.muted)
            feed.value == null -> Text(feed.error ?: "", color = p.warn)
            feed.value.isNullOrEmpty() -> Text(
                str(R.string.feed_empty),
                style = MaterialTheme.typography.bodyMedium, color = p.muted,
            )
            else -> feed.value!!.forEachIndexed { i, item ->
                if (i > 0) Hairline()
                FeedRow(item)
            }
        }
    }
}

@Composable
private fun FeedRow(item: FeedItem) {
    val p = Kb.colors
    val n = item.value.toInt()
    val (glyph, text, tint) = when (item.kind) {
        "streak" -> Triple(
            Glyphs.Flame,
            if (item.me) plural(R.plurals.feed_streak_me, n) else plural(R.plurals.feed_streak, n, item.name, n),
            p.accent,
        )
        "challenge_won" -> Triple(
            Glyphs.Trophy, if (item.me) str(R.string.feed_won_me) else str(R.string.feed_won, item.name), p.noon,
        )
        else -> Triple(Glyphs.Check, if (item.me) str(R.string.feed_day_me) else str(R.string.feed_day, item.name), p.ink)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlyphBadge(glyph, tint, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = p.ink)
        Text(shortWhen(item.at), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}

// ---------- Cuenta ----------

@Composable
private fun AccountDialog(store: Store, onDismiss: () -> Unit, run: Run) {
    val context = LocalContext.current
    val p = Kb.colors
    var name by remember { mutableStateOf(store.socialName) }
    var shareTimes by remember { mutableStateOf(store.socialShareTimes) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(if (confirmDelete) str(R.string.account_delete_title) else str(R.string.account_title), style = MaterialTheme.typography.headlineSmall, color = p.ink) },
        text = {
            if (confirmDelete) {
                Text(
                    str(R.string.account_delete_text),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CodeField(name, { name = it }, str(R.string.account_name_field), code = false)
                ToggleRow(str(R.string.account_share_times), str(R.string.account_share_times_text), shareTimes) { shareTimes = it }
                Text(
                    str(R.string.account_google_text),
                    style = MaterialTheme.typography.bodySmall, color = p.muted,
                )
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(str(R.string.account_sign_out), { onDismiss(); run { Social.signOut(context); null } })
                    GhostButton(str(R.string.account_delete), { confirmDelete = true }, color = p.warn)
                }
            }
        },
        confirmButton = {
            if (confirmDelete) {
                TextButton(onClick = { onDismiss(); run { Social.deleteAccount(context); str(R.string.account_deleted) } }) { Text(str(R.string.common_delete), color = p.warn) }
            } else {
                TextButton(onClick = {
                    onDismiss()
                    run { Social.updateProfile(context, name.trim().takeIf { it.isNotEmpty() }, shareTimes); str(R.string.common_saved) }
                }) { Text(str(R.string.common_save), color = p.accent) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (confirmDelete) confirmDelete = false else onDismiss() }) { Text(str(R.string.common_cancel), color = p.muted) }
        },
    )
}

@Composable
private fun InviteCard(code: String, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val p = Kb.colors
    Panel {
        SectionTitle(Glyphs.People, str(R.string.invite_title))
        Text(
            str(R.string.invite_text),
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Eyebrow(str(R.string.friends_code_field))
        Text(
            code.chunked(4).joinToString(" "),
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace), color = p.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KbButton(str(R.string.invite_add), onAdd, Modifier.weight(1f))
            GhostButton(str(R.string.common_not_now), onDismiss, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CodeField(value: String, onChange: (String) -> Unit, label: String, code: Boolean = true) {
    val p = Kb.colors
    OutlinedTextField(
        value,
        { onChange(if (code) it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) else it.take(24)) },
        label = { Text(label, color = p.muted) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        textStyle = if (code) MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace)
        else MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = p.ink, unfocusedBorderColor = p.line,
            focusedTextColor = p.ink, unfocusedTextColor = p.ink, cursorColor = p.accent,
        ),
    )
}
