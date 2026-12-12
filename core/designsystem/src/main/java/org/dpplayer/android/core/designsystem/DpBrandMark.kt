package org.dpplayer.android.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource

@Composable
fun DpBrandMark(modifier: Modifier = Modifier, description: String? = null) {
    Image(painterResource(R.drawable.dp_brand_mark), description, modifier)
}
