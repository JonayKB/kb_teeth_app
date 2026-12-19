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
import com.jonaykb.kbteeth.data.Store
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

private val SECTIONS = listOf("Ranking", "Retos", "Grupos", "Feed")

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
                notice = (e.message ?: "Error") to false
            }
            busy = false
            signedIn = Social.signedIn(store)
        }
    }
    val signedOut = { signedIn = false }
    val googlePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        run {
            val activity = context.activity() ?: throw ApiError(0, "No se pudo abrir la cuenta de Google")
            Social.finishSignIn(activity, result.data)
            null
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow(if (signedIn) store.socialName.ifBlank { "Compite con tus amigos" } else "Compite con tus amigos")
                Text("Amigos", style = MaterialTheme.typography.headlineLarge, color = p.ink)
            }
            if (signedIn) GhostButton("Cuenta", { account = true })
        }

        when {
            !Api.configured -> Panel {
                SectionTitle(Glyphs.People, "Aún no disponible")
                Text(
                    "Esta versión no tiene servidor configurado para la parte social. Todo lo demás funciona igual.",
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
                        "Te han invitado (código ${it.chunked(4).joinToString(" ")}). Entra y podrás añadirlo con un toque.",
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
                                "${f.name} ya está en tu lista"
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
        Text("Lávate los dientes con tus amigos", style = MaterialTheme.typography.headlineSmall, color = p.ink)
        Text(
            "Cada lavado suma puntos. Gana quien se lava de verdad.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Spacer(Modifier.height(2.dp))
        Perk(Glyphs.Trophy, p.accent, "Ranking semanal", "Y ligas cada mes, de Bronce a Diamante")
        Perk(Glyphs.Flame, p.warn, "Rachas de grupo", "Con tu familia o tu piso: si uno falla, se corta")
        Perk(Glyphs.People, p.night, "Retos de 7 días", "Uno contra uno, gana quien complete más días")
        Spacer(Modifier.height(4.dp))
        KbButton(
            if (busy) "Entrando..." else "Entrar con Google", onSignIn, Modifier.fillMaxWidth(),
            color = p.accent, contentColor = p.onAccent, enabled = !busy,
        )
        Text(
            "Sin registros ni contraseñas. Tus amigos solo ven tus puntos y tu racha.",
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
        PodiumStep("T\u00FA", 1, 92.dp, p.accent, Modifier.weight(1f), crown = true)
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
    var code by remember { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }

    Segmented(listOf("Esta semana", "Este mes"), if (month) 1 else 0, { month = it == 1 })
    Panel {
        val entries = board.value.orEmpty()
        when {
            board.value == null && board.loading -> Text("Cargando...", color = p.muted)
            board.value == null -> Text(board.error ?: "", color = p.warn)
            else -> entries.forEachIndexed { i, e ->
                if (i > 0) Hairline()
                BoardRow(i + 1, e) { if (!e.me) selected = e }
            }
        }
        if (board.value != null && entries.size <= 1) {
            // Aún sin amigos: puestos vacíos y lo que vale cada cosa.
            listOf(2, 3).forEach { rank ->
                Hairline()
                EmptyBoardRow(rank)
            }
            Spacer(Modifier.height(4.dp))
            Eyebrow("Cómo se puntúa")
            ScoreChips()
        }
    }

    Panel {
        SectionTitle(Glyphs.People, "Añadir amigos")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Tu código")
                Text(
                    store.socialCode.chunked(4).joinToString(" "),
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace), color = p.ink,
                )
            }
            KbButton("Compartir", {
                share(context, "Compite conmigo lavándote los dientes en KB Teeth: ${QrCodes.friendContent(store.socialCode)}")
            })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Enseñar mi QR", { showQr = true }, Modifier.weight(1f))
            GhostButton("Escanear QR", {
                val activity = context.activity() ?: return@GhostButton
                QrCodes.scan(
                    activity,
                    onResult = { text ->
                        if (text == null) return@scan
                        val friend = QrCodes.readFriendCode(text)
                        if (friend == null) run { throw ApiError(0, "Ese QR no es de un amigo de KB Teeth") }
                        else run { "${Social.addFriend(context, friend).name} ya está en tu lista".also { reload() } }
                    },
                    onError = { msg -> run { throw ApiError(0, msg) } },
                )
            }, Modifier.weight(1f))
        }
        Hairline()
        CodeField(code, { code = it }, "Código de tu amigo")
        KbButton("Añadir", {
            run {
                val f = Social.addFriend(context, code)
                code = ""
                reload()
                "${f.name} ya está en tu lista"
            }
        }, enabled = code.isNotBlank())
    }

    if (showQr) {
        AlertDialog(
            onDismissRequest = { showQr = false },
            containerColor = p.surface,
            title = { Text("Tu QR de amigo", style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImage(QrCodes.friendContent(store.socialCode), Modifier.fillMaxWidth())
                    Text(
                        "Que lo escanee desde Amigos, o con la cámara del móvil si ya tiene KB Teeth.",
                        style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Cerrar", color = p.muted) } },
        )
    }

    selected?.let { e ->
        AlertDialog(
            onDismissRequest = { selected = null },
            containerColor = p.surface,
            title = { Text(e.name, style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (e.nudgeable) {
                        KbButton("Recordarle que se lave", {
                            selected = null
                            run { Social.nudge(context, e.id); reload(); "Aviso enviado a ${e.name}" }
                        }, Modifier.fillMaxWidth(), glyph = Glyphs.Bell)
                    }
                    KbButton("Retar a 7 días", {
                        selected = null
                        run { Social.challenge(context, e.id); "Reto enviado. Míralo en Retos." }
                    }, Modifier.fillMaxWidth(), color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Trophy)
                    GhostButton("Quitar de amigos", {
                        selected = null
                        run { Social.removeFriend(context, e.id); reload(); null }
                    }, Modifier.fillMaxWidth(), color = p.warn)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Cerrar", color = p.muted) } },
        )
    }
}

@Composable
private fun BoardRow(rank: Int, e: BoardEntry, onClick: () -> Unit) {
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
                Text(if (e.me) "${e.name} (tú)" else e.name, style = MaterialTheme.typography.bodyLarge, color = p.ink)
                LeagueChip(e.league)
            }
            val parts = buildList {
                add("Hoy ${e.today.coerceAtMost(e.goal)}/${e.goal}")
                if (e.streak > 0) add("racha ${e.streak}")
                if (e.lastBrushAt > 0) add("último ${shortWhen(e.lastBrushAt)}")
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${e.points}", style = MaterialTheme.typography.titleLarge, color = p.ink)
            Text("puntos", style = MaterialTheme.typography.bodySmall, color = p.muted)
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
            Text("Esperando a tu amigo", style = MaterialTheme.typography.bodyLarge, color = p.muted)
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
            Triple(Glyphs.Tag, "Etiqueta o QR", "+10"),
            Triple(Glyphs.Check, "Botón", "+5"),
            Triple(Glyphs.Timer, "Temporizador", "+2"),
            Triple(Glyphs.Flame, "Día completo", "+5"),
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

@Composable
private fun LeagueChip(league: String) {
    val p = Kb.colors
    val (label, color) = when (league) {
        "diamond" -> "Diamante" to p.accent
        "gold" -> "Oro" to p.noon
        "silver" -> "Plata" to p.muted
        else -> "Bronce" to p.warn
    }
    Text(
        label,
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = color,
    )
}

// ---------- Retos ----------

@Composable
private fun ChallengesSection(version: Any, run: Run, onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val (list, reload) = rememberLoad(version, onSignedOut = onSignedOut) { Social.challenges(context) }
    var picking by remember { mutableStateOf(false) }

    Panel {
        SectionTitle(Glyphs.Trophy, "Retos de 7 días")
        Text(
            "Empieza el día después de aceptarlo. Gana quien complete más días; si empatáis, quien tenga más puntos.",
            style = MaterialTheme.typography.bodySmall, color = p.muted,
        )
        KbButton("Nuevo reto", { picking = true }, color = p.accent, contentColor = p.onAccent)
    }
    when {
        list.value == null && list.loading -> Text("Cargando...", color = p.muted)
        list.value == null -> Text(list.error ?: "", color = p.warn)
        list.value.isNullOrEmpty() -> Text("No tienes retos. Reta a un amigo.", style = MaterialTheme.typography.bodyMedium, color = p.muted)
        else -> list.value!!.forEach { c -> ChallengeCard(c, run, reload) }
    }

    if (picking) {
        val (friends, _) = rememberLoad(Unit, onSignedOut = onSignedOut) { Social.friends(context) }
        FriendPicker(friends.value, onDismiss = { picking = false }) { f ->
            picking = false
            run { Social.challenge(context, f.id); reload(); "Reto enviado a ${f.name}" }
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
                "pending" -> if (c.incoming) "Te ha retado" else "Esperando respuesta"
                "active" -> if (c.daysLeft > 7) "Empieza mañana" else "Quedan ${c.daysLeft} días"
                else -> when (c.result) {
                    "won" -> "Has ganado"
                    "lost" -> "Has perdido"
                    else -> "Empate"
                }
            },
            color = if (c.result == "won") p.accent else p.muted,
        )
        Text("Tú contra ${c.opponent.name}", style = MaterialTheme.typography.titleLarge, color = p.ink)
        if (c.status != "pending") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ScoreSide("Tú", c.myDays, c.myPoints, Modifier.weight(1f), lead = c.myDays > c.theirDays)
                Text("vs", style = MaterialTheme.typography.titleMedium, color = p.muted)
                ScoreSide(c.opponent.name, c.theirDays, c.theirPoints, Modifier.weight(1f), lead = c.theirDays > c.myDays)
            }
        }
        if (c.status == "pending") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (c.incoming) {
                    KbButton("Aceptar", { run { Social.answer(context, c.id, true); reload(); "Reto aceptado: empieza mañana" } }, color = p.accent, contentColor = p.onAccent)
                    GhostButton("Rechazar", { run { Social.answer(context, c.id, false); reload(); null } })
                } else {
                    GhostButton("Cancelar", { run { Social.answer(context, c.id, false); reload(); null } })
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
        Text("$name · $points pts", style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun FriendPicker(friends: List<Friend>?, onDismiss: () -> Unit, onPick: (Friend) -> Unit) {
    val p = Kb.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text("¿A quién retas?", style = MaterialTheme.typography.headlineSmall, color = p.ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    friends == null -> Text("Cargando...", color = p.muted)
                    friends.isEmpty() -> Text("Primero añade amigos en Ranking.", color = p.muted)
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = p.muted) } },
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
        groups.value == null && groups.loading -> Text("Cargando...", color = p.muted)
        groups.value == null -> Text(groups.error ?: "", color = p.warn)
        groups.value.isNullOrEmpty() -> Text(
            "En un grupo la racha es de todos: sube cada día que todos completáis, y se corta si uno falla.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        else -> groups.value!!.forEach { g -> GroupCard(g, run, reload) }
    }

    Panel {
        SectionTitle(Glyphs.People, "Nuevo grupo")
        CodeField(name, { name = it }, "Nombre (familia, piso, clase...)", code = false)
        KbButton("Crear", { run { Social.createGroup(context, name); name = ""; reload(); "Grupo creado. Invita con su código." } }, enabled = name.isNotBlank())
        Hairline()
        CodeField(code, { code = it }, "Código del grupo")
        KbButton("Unirme", { run { Social.joinGroup(context, code); code = ""; reload(); "Ya estás en el grupo" } }, enabled = code.isNotBlank())
    }
}

@Composable
private fun GroupCard(g: Group, run: Run, reload: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Racha de grupo")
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
                Text(if (m.me) "${m.name} (tú)" else m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = p.ink)
                Text("${m.today.coerceAtMost(m.goal)}/${m.goal}", style = MaterialTheme.typography.labelLarge, color = p.muted)
            }
        }
        Hairline()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                g.code.chunked(4).joinToString(" "), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace), color = p.ink,
            )
            GhostButton("Invitar", {
                share(context, "Únete a mi grupo \"${g.name}\" en KB Teeth con el código ${g.code}\nhttps://teeth.jonaykb.com")
            })
            GhostButton("Salir", { run { Social.leaveGroup(context, g.id); reload(); null } }, color = p.warn)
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
            feed.value == null && feed.loading -> Text("Cargando...", color = p.muted)
            feed.value == null -> Text(feed.error ?: "", color = p.warn)
            feed.value.isNullOrEmpty() -> Text(
                "Aquí verás cuándo tus amigos completan el día, sus rachas y los retos que ganan.",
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
    val who = if (item.me) "Has" else "${item.name} ha"
    val (glyph, text, tint) = when (item.kind) {
        "streak" -> Triple(Glyphs.Flame, (if (item.me) "Llevas" else "${item.name} lleva") + " ${item.value} días de racha", p.accent)
        "challenge_won" -> Triple(Glyphs.Trophy, "$who ganado un reto", p.noon)
        else -> Triple(Glyphs.Check, "$who completado el día", p.ink)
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
        title = { Text(if (confirmDelete) "¿Borrar tu cuenta?" else "Tu cuenta", style = MaterialTheme.typography.headlineSmall, color = p.ink) },
        text = {
            if (confirmDelete) {
                Text(
                    "Se borran del servidor tus lavados compartidos, amigos, grupos y retos. En el móvil no cambia nada.",
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CodeField(name, { name = it }, "Nombre que ven tus amigos", code = false)
                ToggleRow("Enseñar la hora", "Tus amigos ven a qué hora te lavaste por última vez", shareTimes) { shareTimes = it }
                Text(
                    "Entraste con tu cuenta de Google: en otro móvil, entra con la misma y lo recuperas todo.",
                    style = MaterialTheme.typography.bodySmall, color = p.muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Cerrar sesión", { onDismiss(); run { Social.signOut(context); null } })
                    GhostButton("Borrar cuenta", { confirmDelete = true }, color = p.warn)
                }
            }
        },
        confirmButton = {
            if (confirmDelete) {
                TextButton(onClick = { onDismiss(); run { Social.deleteAccount(context); "Cuenta borrada" } }) { Text("Borrar", color = p.warn) }
            } else {
                TextButton(onClick = {
                    onDismiss()
                    run { Social.updateProfile(context, name.trim().takeIf { it.isNotEmpty() }, shareTimes); "Guardado" }
                }) { Text("Guardar", color = p.accent) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (confirmDelete) confirmDelete = false else onDismiss() }) { Text("Cancelar", color = p.muted) }
        },
    )
}

@Composable
private fun InviteCard(code: String, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val p = Kb.colors
    Panel {
        SectionTitle(Glyphs.People, "Te han invitado")
        Text(
            "Añade a quien te ha enviado el enlace y empezad a competir.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Eyebrow("Código de tu amigo")
        Text(
            code.chunked(4).joinToString(" "),
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace), color = p.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KbButton("Añadir amigo", onAdd, Modifier.weight(1f))
            GhostButton("Ahora no", onDismiss, Modifier.weight(1f))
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
