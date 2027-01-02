package com.getbeamlink.billing

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.getbeamlink.R

/** Price of sponsoring while settings are open, null until Play offers it. Also says how a payment went. */
@Composable
internal fun rememberSponsorPrice(): String? {
    val context = LocalContext.current
    val sponsor = remember { Sponsor.get(context) }
    LaunchedEffect(sponsor) { sponsor.load() }
    LaunchedEffect(sponsor) {
        sponsor.outcomes.collect { outcome ->
            val text = when (outcome) {
                Sponsor.Outcome.THANKS -> R.string.sponsor_thanks
                Sponsor.Outcome.PENDING -> R.string.sponsor_pending
                Sponsor.Outcome.FAILED -> R.string.sponsor_failed
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }
    val price by sponsor.price.collectAsState()
    return price
}
