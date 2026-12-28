package id.koyami.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable data class ShopItem(val id: String, val kind: String = "", val name: String = "", val description: String = "", val price: Int = 0, val listPrice: Int = 0, val owned: Boolean = false, val payload: JsonObject = JsonObject(emptyMap()))
@Serializable data class ShopData(val coins: Long? = null, val shields: Int = 0, val freeShields: Int = 0, val tickets: Int = 0, val items: List<ShopItem> = emptyList())
@Serializable data class BuyReq(val itemId: String, val requestId: String)
@Serializable data class BuyRes(val duplicate: Boolean = false, val balance: Long? = null, val user: AuthUser? = null)

/** Isi Shop per akun: memori + snapshot disk, dan dimuat dari server sejak app dibuka -> layar Shop langsung tampil, tanpa spinner. */
object ShopCache {
    private var mem: Pair<Long, ShopData>? = null
    private fun uid() = Auth.user?.id ?: 0L
    fun get(): ShopData? {
        val u = uid()
        mem?.takeIf { it.first == u }?.let { return it.second }
        return Net.readSnap("shop-$u", ShopData.serializer())?.also { mem = u to it }
    }
    fun put(d: ShopData) { val u = uid(); mem = u to d; Net.writeSnap("shop-$u", ShopData.serializer(), d); d.coins?.let { CoinStore.set(it) } }
    suspend fun prefetch() { try { put(Net.api.shop().data) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
}

private class ShopVm : androidx.lifecycle.ViewModel() {
    var data by mutableStateOf(ShopCache.get())
    var error by mutableStateOf(false)
    var loading by mutableStateOf(data == null)
    /** Item yang pembeliannya masih diproses server (tombolnya jadi "Memproses…"). */
    val buying = mutableStateListOf<String>()

    init { load() }

    /**
     * Pasang ([on] = true) atau lepas item yang sudah dimiliki; langsung tampil di profil.
     * [after] = pembelian yang harus berhasil dulu sebelum server diminta memasang.
     */
    fun equip(item: ShopItem, on: Boolean, after: CompletableDeferred<Boolean>? = null) {
        val old = Auth.user ?: return
        val id = if (on) payloadId(item).ifBlank { item.id } else ""
        val kind = item.kind
        fun AuthUser.put(v: String) = when (kind) { "frame" -> copy(frame = v); "card" -> copy(card = v); else -> copy(theme = v) }
        val prev = when (kind) { "frame" -> old.frame; "card" -> old.card; else -> old.theme }
        val req = when (kind) { "frame" -> StyleReq(frame = id); "card" -> StyleReq(card = id); else -> StyleReq(theme = id) }
        var bought = true
        Auth.setting(
            { it.put(id) }, { it.put(prev) },
            {
                bought = after?.await() ?: true
                check(bought)
                Net.api.updateStyle(req).data.put(id) // pilihan terakhir tidak boleh ditimpa balasan lama
            }
        ) { e ->
            // Kalau pembeliannya yang gagal, popup "Gagal membeli" sudah cukup.
            if (e != null && bought) Popups.info(if (on) "Gagal memasang" else "Gagal melepas", e.friendly())
        }
    }

    fun load() {
        // Sudah ada isi tersimpan: tampil dulu, server menyegarkan diam-diam di belakang (spinner hanya saat benar-benar kosong).
        if (data == null) loading = true
        error = false
        viewModelScope.launch {
            try { Net.api.shop().data.let { if (buying.isEmpty()) { data = it; ShopCache.put(it) } } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (data == null) error = true }
            finally { loading = false }
        }
    }

    /** Beli item. Saldo, stok, dan status punya langsung berubah; bingkai/tema/kartu langsung dipakai. false = masih diproses. */
    fun buy(item: ShopItem): Boolean {
        if (data == null || item.id in buying) return false
        buying.add(item.id)
        val cosmetic = item.kind !in consumableKinds
        fun apply(sign: Int) {
            data = data?.let { d ->
                d.copy(
                    coins = (CoinStore.balance ?: d.coins)?.minus(sign * item.price.toLong()),
                    shields = if (item.kind == "shield") d.shields + sign else d.shields,
                    tickets = if (item.kind == "ticket") d.tickets + sign * (item.payload["chapters"]?.jsonPrimitive?.intOrNull ?: 0) else d.tickets,
                    items = d.items.map { if (it.id == item.id && cosmetic) it.copy(owned = sign > 0) else it }
                )
            }
            data?.let(ShopCache::put)
        }
        apply(1)
        val result = CompletableDeferred<Boolean>()
        if (cosmetic) equip(item, true, result)
        // Bukan viewModelScope: keluar dari Shop tidak boleh memutus pembelian yang sedang berjalan.
        MainScope().launch {
            try {
                val res = Net.api.shopBuy(BuyReq(item.id, java.util.UUID.randomUUID().toString())).data
                // Jangan timpa item yang baru dipasang dengan data lama dari respons pembelian.
                res.user?.let { u -> val now = Auth.user; Auth.update(if (now == null) u else u.copy(frame = now.frame, card = now.card, theme = now.theme)) }
                if (buying.size == 1) res.balance?.let { b -> data = data?.copy(coins = b); data?.let(ShopCache::put) }
                result.complete(true)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                apply(-1)
                result.complete(false)
                Popups.info("Gagal membeli", e.friendly())
            }
            finally { buying.remove(item.id) }
            try { Net.api.shop().data.let { if (buying.isEmpty()) { data = it; ShopCache.put(it) } } } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        return true
    }
}

private val ShopItem.premiumFrame get() = kind == "frame" && isImageFrame(payload["id"]?.jsonPrimitive?.contentOrNull)

private fun payloadId(item: ShopItem): String = item.payload["id"]?.jsonPrimitive?.contentOrNull.orEmpty()

private fun coinText(n: Int): String = coinText(n.toLong())
private fun coinText(n: Long): String = java.text.NumberFormat.getIntegerInstance(Lang.locale).format(n)

private val consumableKinds = listOf("shield", "ticket")

private val cosmeticKinds = listOf("frame" to "Bingkai", "theme" to "Tema", "card" to "Kartu")

@Composable
fun ShopScreen(onBack: () -> Unit, onHistory: () -> Unit = {}, onPurchases: () -> Unit = {}) {
    val vm: ShopVm = androidx.lifecycle.viewmodel.compose.viewModel()
    val tick = rememberTick()
    val ctx = LocalContext.current
    val d = vm.data
    var confirming by remember { mutableStateOf<ShopItem?>(null) }
    var previewing by remember { mutableStateOf<ShopItem?>(null) }
    var redeem by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf("frame") }
    var picked by rememberSaveable { mutableStateOf("") }

    val onBuy: (ShopItem) -> Unit = {
        if (Auth.isGuest) Popups.info("Masuk dulu", "Masuk ke akunmu untuk membeli item di Shop.") else confirming = it
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 4.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Ic.Left, "Kembali", tint = TextMain) }
            Text("Shop", color = TextMain, fontSize = 20.sp, modifier = Modifier.weight(1f))
            IconButton({ redeem = true }) { Icon(Ic.Ticket, "Redeem", tint = TextMain) }
            if (!Auth.isGuest) IconButton(onPurchases) { Icon(Ic.Clock, "Riwayat pembelian", tint = TextMain) }
        }
        if (d != null) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            (CoinStore.balance ?: d.coins)?.let { BalanceChip(it, if (Auth.isGuest) null else onHistory) }
        }
        HorizontalDivider(color = Line)
        when {
            d != null -> {
                val consumables = consumableKinds.flatMap { k -> d.items.filter { it.kind == k } }
                val tabs = cosmeticKinds.filter { (k, _) -> d.items.any { it.kind == k } } +
                    (if (consumables.isEmpty()) emptyList() else listOf("item" to "Item"))
                val active = if (tabs.any { it.first == tab }) tab else tabs.firstOrNull()?.first.orEmpty()
                if (tabs.isNotEmpty()) CategoryTabs(tabs, active) { tick(); tab = it }
                if (active == "item") {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp)) {
                        items(consumables, key = { it.id }) { item ->
                            val shield = item.kind == "shield"
                            ConsumableRow(item, if (shield) "Gratis ${d.freeShields}/3 · Punya ${d.shields}/2" else "Sisa ${d.tickets} chapter", shield && d.shields >= 2, item.id in vm.buying) { onBuy(item) }
                            HorizontalDivider(thickness = 0.5.dp, color = Line)
                        }
                    }
                } else {
                    val list = d.items.filter { it.kind == active }.sortedBy { it.price }
                    val sel = list.firstOrNull { it.id == picked } ?: list.firstOrNull { isEquipped(it) } ?: list.firstOrNull()
                    if (sel == null) Text("Belum ada item di Shop.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 48.dp))
                    else {
                        SelectedPreview(sel, if (sel.kind == "card" && Auth.user != null) ({ previewing = sel }) else null)
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)) {
                            items(list.chunked(3), key = { it.first().id }) { line ->
                                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    line.forEach { item -> ItemTile(item, item.id == sel.id, isEquipped(item), { picked = item.id }, Modifier.weight(1f)) }
                                    repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        val equipped = isEquipped(sel)
                        val busy = sel.id in vm.buying
                        ActionButton(
                            if (busy) "Memproses…" else if (!sel.owned) (if (sel.premiumFrame) "Khusus Premium" else "Beli") else if (equipped) "Lepas" else "Pakai",
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), !busy, primary = !equipped
                        ) { if (!sel.owned && sel.premiumFrame) Popups.info("Khusus Koyami Premium", "Bingkai bergerak gratis untuk pengguna Koyami Premium.") else if (!sel.owned) onBuy(sel) else { tick(); vm.equip(sel, !equipped) } }
                    }
                }
            }
            vm.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(size = 120.dp) }
            else -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Gagal memuat Shop.", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                TextButton(vm::load) { Text("Coba lagi", color = TextMain) }
            }
        }
    }

    if (redeem) RedeemDialog { redeem = false }

    previewing?.let { item ->
        val u = Auth.user
        if (u != null) UserPreviewPopup(
            u.id, u.username, u.name, u.avatarV, u.level, u.verified, u.isOwner, u.premium, 0, 0, -1L, "", u.frame,
            { previewing = null }, { previewing = null }, cardOverride = payloadId(item).ifBlank { item.id }
        )
    }

    confirming?.let { item ->
        val bal = CoinStore.balance ?: d?.coins ?: 0L
        val unit = "Coins"
        val enough = bal >= item.price
        KoPopup(
            "Beli ${item.name}?", { confirming = null },
            if (enough) "Harga ${coinText(item.price)} $unit. Saldo kamu ${coinText(bal)} $unit." else "Saldo $unit kamu belum cukup (${coinText(bal)} dari ${coinText(item.price)}).",
            if (enough) (if (item.kind in consumableKinds) "Beli" else "Beli & pakai") else null, if (enough) "Batal" else "Tutup",
            onConfirm = {
                confirming = null; tick()
                if (vm.buy(item)) toast(ctx, if (item.kind in consumableKinds) "Berhasil dibeli" else "Berhasil dibeli dan dipakai")
            }, header = { ItemPreview(item, 84.dp) }
        )
    }
}

@Composable
private fun BalanceChip(coins: Long, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.clip(shape).background(CardBg).border(1.dp, CoinGold.copy(alpha = 0.55f), shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        CoinIcon(20.dp)
        Text(coinText(rememberCountUp(coins)), color = TextMain, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Item frame/tema ini sedang dipakai di profil. */
private fun isEquipped(item: ShopItem): Boolean {
    val u = Auth.user ?: return false
    val id = payloadId(item).ifBlank { item.id }
    return when (item.kind) { "frame" -> u.frame == id; "theme" -> u.theme == id; "card" -> u.card == id; else -> false }
}

@Composable
private fun ItemPreview(item: ShopItem, size: Dp, animate: Boolean = true) {
    val id = payloadId(item)
    when (item.kind) {
        "frame" -> Box(Modifier.size(size), Alignment.Center) {
            val u = Auth.user
            // frame bergambar: ornamen keluar dari area avatar, jadi avatar diperkecil agar seluruh frame muat di area pratinjau
            FramedAvatar(u?.id ?: 0, u?.name ?: "?", u?.avatarV ?: 0, if (isImageFrame(id)) size * 0.76f else if (isArtFrame(id)) size * 0.62f else size * 0.8f, id, animate = animate)
        }
        "theme" -> Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.2f)).background(Color(0xFF2C2C2E))) {
            ProfileThemes[id]?.let { t -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(t.a, t.b)))) }
        }
        "card" -> CardFxPreview(id, size)
        "shield", "ticket" -> Box(Modifier.size(size), Alignment.Center) { Icon(if (item.kind == "shield") Ic.Shield else Ic.Ticket, null, tint = Accent, modifier = Modifier.size(size * 0.55f)) }
        else -> Box(Modifier.size(size), Alignment.Center) { Icon(Ic.StarOn, null, tint = Color(0xFFFFC53D), modifier = Modifier.size(size * 0.55f)) }
    }
}

@Composable
private fun ConsumableRow(item: ShopItem, stock: String, full: Boolean, busy: Boolean, onBuy: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (item.kind == "shield") Ic.Shield else Ic.Ticket, null, tint = TextMain, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(item.name, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stock, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!full) Box(Modifier.padding(top = 4.dp)) { Price(item) }
        }
        ActionButton(if (busy) "Memproses…" else if (full) "Penuh" else "Beli", Modifier.width(100.dp), !full && !busy, onClick = onBuy)
    }
}

@Composable
private fun CategoryTabs(tabs: List<Pair<String, String>>, active: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).clip(RoundedCornerShape(10.dp)).background(CardBg).padding(3.dp)) {
        tabs.forEach { (kind, label) ->
            val on = kind == active
            Box(Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Line else Color.Transparent).clickable { onSelect(kind) }, Alignment.Center) {
                Text(label, color = if (on) TextMain else Muted, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Satu-satunya pratinjau bergerak di layar: item yang sedang dipilih. */
@Composable
private fun SelectedPreview(item: ShopItem, onPreview: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp).clip(RoundedCornerShape(16.dp)).background(CardBg)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(128.dp), Alignment.Center) { ItemPreview(item, 128.dp) }
            Text(item.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            if (item.owned) Text(if (isEquipped(item)) "Sedang dipakai" else "Sudah punya", color = if (isEquipped(item)) CoinGold else Muted, fontSize = 12.sp)
            else Price(item)
        }
        if (onPreview != null) Box(Modifier.align(Alignment.TopEnd).size(44.dp).clickable(onClick = onPreview), Alignment.Center) {
            Icon(Ic.Eye, "Pratinjau", tint = Muted, modifier = Modifier.size(20.dp))
        }
    }
}

/** Kotak kecil tanpa animasi; ketuk untuk memilih. */
@Composable
private fun ItemTile(item: ShopItem, selected: Boolean, equipped: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.clip(shape).background(CardBg).border(1.5.dp, if (selected) Color.White else Color.Transparent, shape).clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp), Alignment.Center) { ItemPreview(item, 72.dp, animate = false) }
        Box(Modifier.padding(top = 8.dp).height(18.dp), Alignment.Center) {
            if (item.owned) Text(if (equipped) "Dipakai" else "Punya", color = if (equipped) CoinGold else Muted, fontSize = 11.sp, maxLines = 1)
            else if (item.premiumFrame) Text("Premium", color = CoinGold, fontSize = 11.sp, maxLines = 1)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                CoinIcon(12.dp)
                Text(coinText(item.price), color = TextMain, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, modifier: Modifier, enabled: Boolean, primary: Boolean = false, onClick: () -> Unit) {
    Box(modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(if (primary && enabled) Color.White else Line).clickable(enabled = enabled, onClick = onClick), Alignment.Center) {
        Text(text, color = if (!enabled) Muted else if (primary) Color.Black else TextMain, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun Price(item: ShopItem) {
    if (item.premiumFrame) { Text("Gratis untuk Premium", color = CoinGold, fontSize = 12.sp, maxLines = 1); return }
    Row(verticalAlignment = Alignment.CenterVertically) {
        CoinIcon(13.dp)
        Text(coinText(item.price), color = TextMain, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
        if (item.listPrice > item.price) Text(coinText(item.listPrice), color = Muted, fontSize = 10.sp, textDecoration = TextDecoration.LineThrough, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
    }
}
