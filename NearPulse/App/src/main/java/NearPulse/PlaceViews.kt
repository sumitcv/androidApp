package com.nearpulse.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Adds the result list in the chosen view mode to a LazyColumn. */
fun LazyListScope.placeItems(
    places: List<PlaceWithDistance>,
    mode: ViewMode,
    bilingual: Boolean,
    onOpen: (Place) -> Unit,
) {
    when (mode) {
        ViewMode.COMPACT -> items(places, key = { "c-" + it.place.id }) { CompactRow(it, onOpen) }
        ViewMode.CARD -> items(places, key = { "k-" + it.place.id }) { PlaceCard(it, bilingual, onOpen) }
        ViewMode.TABLE -> {
            if (places.isNotEmpty()) item(key = "tableHeader") { TableHeader() }
            items(places, key = { "t-" + it.place.id }) { TableRow(it, onOpen) }
        }
    }
}

@Composable
private fun CompactRow(item: PlaceWithDistance, onOpen: (Place) -> Unit) {
    val p = LocalPalette.current
    val place = item.place
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onOpen(place) }
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(place.icon, fontSize = 18.sp, modifier = Modifier.width(30.dp))
            Text(
                place.name,
                color = p.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            place.hotelStars?.let {
                Text("$it★", color = p.star, fontSize = 12.sp, fontWeight = FontWeight.Bold, style = TabularNums)
                Spacer(Modifier.width(6.dp))
            }
            RatingText(place.rating)
            Spacer(Modifier.width(8.dp))
            DistancePill(item.distanceMeters)
        }
        HorizontalDivider(color = p.border.copy(alpha = 0.6f), modifier = Modifier.padding(start = 46.dp))
    }
}

@Composable
private fun PlaceCard(item: PlaceWithDistance, bilingual: Boolean, onOpen: (Place) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val place = item.place
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button) { onOpen(place) }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(place.icon, fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(place.name, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RatingText(place.rating, place.userRatingCount, showCount = true)
                    Spacer(Modifier.width(8.dp))
                    OpenBadge(place.openNow, bilingual)
                }
            }
            DistancePill(item.distanceMeters)
        }
        Spacer(Modifier.height(8.dp))
        Text(place.specialty(), color = p.textMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HotelStarBadge(place.hotelStars)
            place.categories.take(3).forEach { Badge("${it.emoji} ${it.label(bilingual)}", p.accent) }
            Format.tariff(place.priceLevel)?.let { Badge(it, p.textMuted) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            place.phone?.let { phone ->
                CardAction("📞 $phone", Modifier.weight(1f)) { IntentActions.dial(context, phone) }
            }
            CardAction("🗺 Google Maps", Modifier.weight(1f)) { IntentActions.openInMaps(context, place) }
        }
    }
}

@Composable
private fun CardAction(text: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
    ) {
        Text(text, color = p.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TabularNums)
    }
}

@Composable
private fun TableHeader() {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .background(p.cardAlt)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderCell("Place & Rating", Modifier.weight(1f))
        HeaderCell("Distance", Modifier.width(76.dp))
        HeaderCell("Action", Modifier.width(70.dp))
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) {
    Text(text, color = LocalPalette.current.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
private fun TableRow(item: PlaceWithDistance, onOpen: (Place) -> Unit) {
    val p = LocalPalette.current
    val context: Context = LocalContext.current
    val place = item.place
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .background(p.card)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onOpen(place) }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${place.icon} ${place.name}", color = p.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RatingText(place.rating, place.userRatingCount, showCount = true)
                    place.hotelStars?.let {
                        Spacer(Modifier.width(6.dp))
                        Text("· $it-Star", color = p.star, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, style = TabularNums)
                    }
                }
            }
            Text(
                Format.distance(item.distanceMeters),
                style = TabularNums,
                color = p.accent2,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(76.dp),
            )
            val phone = place.phone
            Text(
                if (phone != null) "📞 Call" else "—",
                color = if (phone != null) p.accent else p.textMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .widthIn(min = 70.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (phone != null) Modifier.clickable(role = Role.Button) { IntentActions.dial(context, phone) } else Modifier)
                    .padding(vertical = 6.dp),
            )
        }
        HorizontalDivider(color = p.border)
    }
}
