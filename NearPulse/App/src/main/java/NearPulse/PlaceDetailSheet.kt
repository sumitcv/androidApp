package com.nearpulse.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailSheet(place: Place, fix: LocationFix?, bilingual: Boolean, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val distance = fix?.distanceTo(place)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = p.card) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(place.icon, fontSize = 30.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(place.name, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RatingText(place.rating, place.userRatingCount, showCount = true)
                        Spacer(Modifier.width(8.dp))
                        OpenBadge(place.openNow, bilingual)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HotelStarBadge(place.hotelStars)
                place.categories.forEach { Badge("${it.emoji} ${it.label(bilingual)}", p.accent) }
            }

            DetailSection(if (bilingual) "📍 पता · Address" else "📍 Address", place.address.ifBlank { "Address not listed" })
            DetailSection(if (bilingual) "✨ खासियत · What's here" else "✨ What's here", place.specialty())

            if (place.hotelStars != null || place.priceLevel != null) {
                val parts = listOfNotNull(
                    place.hotelStars?.let { "$it-Star hotel" },
                    Format.tariff(place.priceLevel)?.let { "Tariff: $it" },
                )
                DetailSection(if (bilingual) "🏨 होटल · Hotel info" else "🏨 Hotel info", parts.joinToString(" · "), tabular = true)
            }

            val travel = if (distance != null) {
                "${Format.distance(distance)} away · 🚶 ~${Format.minutes(Format.walkMinutes(distance))} walk · " +
                    "🚗 ~${Format.minutes(Format.driveMinutes(distance))} drive"
            } else "Waiting for GPS to estimate distance"
            DetailSection(if (bilingual) "🧭 दूरी · Distance" else "🧭 Distance", travel, tabular = true)
            DetailSection(if (bilingual) "🌐 निर्देशांक · Coordinates" else "🌐 Coordinates", Format.coordinates(place.lat, place.lng), tabular = true)
            place.phone?.let { DetailSection(if (bilingual) "☎️ फ़ोन · Phone" else "☎️ Phone", it, tabular = true) }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val phone = place.phone
                Button(
                    onClick = { phone?.let { IntentActions.dial(context, it) } },
                    enabled = phone != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent2, contentColor = p.onAccent),
                ) {
                    Text(if (phone != null) "📞 Call Now" else "📞 No phone", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { IntentActions.navigate(context, place) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                ) {
                    Text("🧭 Start Navigation", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { IntentActions.openInMaps(context, place) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("🗺 View on Google Maps", color = p.text)
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, body: String, tabular: Boolean = false) {
    val p = LocalPalette.current
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = p.border)
    Spacer(Modifier.height(10.dp))
    Text(title, color = p.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(3.dp))
    Text(body, color = p.text, fontSize = 14.sp, lineHeight = 19.sp, style = if (tabular) TabularNums else androidx.compose.ui.text.TextStyle.Default)
}
