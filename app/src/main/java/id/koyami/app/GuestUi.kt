package id.koyami.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text

@Composable
fun GuestCard(icon: ImageVector, title: String, desc: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CardBg).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(Line), Alignment.Center) {
            Icon(icon, null, tint = TextMain, modifier = Modifier.size(30.dp))
        }
        Text(title, color = TextMain, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        Text(desc, color = Muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        Row(
            Modifier.padding(top = 20.dp).fillMaxWidth().height(48.dp).clip(CircleShape).background(Accent).clickable { GuestGate.openUpgrade() },
            Arrangement.Center, Alignment.CenterVertically
        ) {
            Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
            Text("Masuk dengan Google", color = OnAccent, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
fun GuestBar(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(CardBg).clickable { GuestGate.openUpgrade() }.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 10.dp))
        Box(Modifier.height(34.dp).clip(CircleShape).background(Accent).padding(horizontal = 16.dp), Alignment.Center) {
            Text("Masuk", color = OnAccent, fontSize = 13.sp)
        }
    }
}
