package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vrngmu.lko.data.model.UserProfile
import ru.vrngmu.lko.ui.theme.*

@Composable
fun ProfileScreen(
    userProfile: UserProfile?,
    onLogoutClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Профиль",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = SlateDark,
            modifier = Modifier
                .align(Alignment.Start)
                .padding(bottom = 24.dp)
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(IndigoBackground, shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "👨‍⚕️", fontSize = 40.sp)
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = userProfile?.fullName ?: "Дюмин Вадим Иванович",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateDark
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Студент ВГМУ им. Н.Н. Бурденко",
                    fontSize = 14.sp,
                    color = SlateMedium
                )

                Spacer(modifier = Modifier.height(24.dp))
                Divider(color = SlateLight)
                Spacer(modifier = Modifier.height(16.dp))

                ProfileDetailRow(label = "Группа", value = userProfile?.group ?: "П-301")
                ProfileDetailRow(label = "Факультет", value = userProfile?.faculty ?: "Педиатрический")
                ProfileDetailRow(label = "Квалификация", value = "Врач - педиатр")
                ProfileDetailRow(label = "Статус", value = "Активный студент")
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onLogoutClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        ) {
            Text(text = "Выйти из аккаунта", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ProfileDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = SlateMedium, fontSize = 14.sp)
        Text(text = value, color = SlateDark, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}
