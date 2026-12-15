package com.barsentinel.ui.buddy

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.data.local.ContactEntity
import com.barsentinel.di.AppContainer
import com.barsentinel.ui.components.BentoCard
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.components.LoadingRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.components.ProfileAvatar
import com.barsentinel.ui.home.HomeUiState
import com.barsentinel.ui.home.HomeViewModel
import com.barsentinel.ui.home.HomeViewModelFactory
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoOnTileMuted
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSos
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextPrimary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Buddy tab (Direction A): who is watching you, requests for you, and
 * the plans you watch — one place, real Firestore/Room state only.
 *
 * Each section is its own colour block so the page reads at a glance:
 * teal for the buddy watching you, a mustard band for requests, a
 * slate band for plans you watch, teal-soft for trusted contacts.
 * The request and watching cards themselves live in
 * [BuddyIncomingContent] and [BuddyWatchingContent], unchanged.
 */
@Composable
fun BuddyScreen(
    onOpenProfile: () -> Unit,
    onOpenYouContacts: () -> Unit
) {
    val app = LocalContext.current.applicationContext as BarSentinelApp
    val homeViewModel: HomeViewModel = viewModel(
        factory = HomeViewModelFactory(app.container)
    )
    val contactsViewModel: BuddyContactsViewModel = viewModel(
        factory = BuddyContactsViewModelFactory(app.container)
    )
    val homeState by homeViewModel.state.collectAsState()
    val contacts by contactsViewModel.contacts.collectAsState()
    var incomingLoading by remember { mutableStateOf(true) }
    var incomingUnavailable by remember { mutableStateOf(false) }
    // Re-read the buddy acceptance and the trusted contacts on entry:
    // a decision, or a contact edit under You, may have landed while
    // another tab was in front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                homeViewModel.onResume()
                contactsViewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 14.dp, bottom = 24.dp)
        ) {
            WatchingYouHero(homeState)
            Spacer(modifier = Modifier.height(22.dp))

            SectionBand(
                icon = Icons.Filled.Group,
                title = stringResource(R.string.buddy_requests_for_you),
                hint = stringResource(R.string.buddy14_requests_hint),
                containerColor = BentoMustard,
                contentColor = BentoMustardInk
            )
            Spacer(modifier = Modifier.height(12.dp))
            BuddyIncomingContent(
                onOpenProfile = onOpenProfile,
                onStatus = { loading, unavailable ->
                    incomingLoading = loading
                    incomingUnavailable = unavailable
                }
            )
            Spacer(modifier = Modifier.height(22.dp))

            SectionBand(
                icon = Icons.Filled.Visibility,
                title = stringResource(R.string.buddy_you_are_watching),
                hint = stringResource(R.string.buddy14_watching_hint),
                containerColor = BentoSlate,
                contentColor = BentoOnTile
            )
            Spacer(modifier = Modifier.height(12.dp))
            BuddyWatchingContent(
                suppressLoading = incomingLoading,
                suppressUnavailable = incomingUnavailable
                // Empty is never suppressed: nobody watching you says
                // nothing about who you watch, and a bare section
                // band with nothing under it reads as broken.
            )
            Spacer(modifier = Modifier.height(22.dp))

            // Trusted contacts also receive the SOS message; the editor
            // lives under You, this tile is the signpost.
            TrustedContactsCard(
                contacts = contacts,
                onClick = onOpenYouContacts
            )
        }
    }
}

/** Full-width colour band that heads a section: chip, title, one teaching line. */
@Composable
private fun SectionBand(
    icon: ImageVector,
    title: String,
    hint: String,
    containerColor: Color,
    contentColor: Color
) {
    BentoCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = containerColor,
        contentColor = contentColor
    ) {
        BentoIconChip(
            icon = icon,
            containerColor = BentoSurface,
            contentColor = contentColor
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = contentColor,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = hint,
                color = contentColor,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
    }
}

/**
 * Who watches the current plan, from the same state Home shows.
 * "Watching" only when this exact version was really accepted; a
 * named buddy who has not accepted (or declined) is said plainly,
 * on its own colour so it never reads as cover you do not have.
 * Call and Message use the number entered for the buddy and open
 * the dialler / messaging app — neither acts by itself.
 */
@Composable
private fun WatchingYouHero(state: HomeUiState) {
    if (state is HomeUiState.Loading) {
        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
            LoadingRow(stringResource(R.string.common_loading))
        }
        return
    }
    val buddyName = when (state) {
        is HomeUiState.Live -> state.buddyName
        is HomeUiState.Escalating -> state.buddyName
        is HomeUiState.Proposed -> state.buddyName
        else -> null
    }
    val buddyPhone = when (state) {
        is HomeUiState.Live -> state.buddyPhone
        is HomeUiState.Escalating -> state.buddyPhone
        is HomeUiState.Proposed -> state.buddyPhone
        else -> null
    }
    val acceptance = when (state) {
        is HomeUiState.Live -> state.acceptance
        is HomeUiState.Escalating -> state.acceptance
        is HomeUiState.Proposed -> state.acceptance
        else -> null
    }
    if (buddyName.isNullOrBlank()) {
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoTealSoft,
            contentColor = BentoInk
        ) {
            BentoIconChip(
                icon = Icons.Filled.Shield,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.buddy_nobody_watching),
                color = BentoInk,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.buddy14_nobody_hint),
                color = BentoSlate,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
        }
        return
    }
    if (acceptance != "ACCEPTED") {
        val declined = acceptance == "DECLINED"
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = if (declined) BentoBrickSoft else BentoMustardSoft,
            contentColor = if (declined) BentoBrick else BentoMustardInk
        ) {
            BentoPill(
                text = stringResource(
                    if (declined) R.string.buddy14_declined_pill
                    else R.string.buddy14_waiting_accept
                ),
                containerColor = BentoSurface,
                contentColor = if (declined) BentoBrick else BentoMustardInk
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(
                    name = buddyName,
                    size = 56.dp,
                    containerColor = BentoSurface,
                    contentColor = if (declined) BentoBrick else BentoMustardInk
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buddyName,
                        color = TextPrimary,
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            if (declined) R.string.home_buddy_declined
                            else R.string.home_buddy_not_accepted
                        ),
                        color = if (declined) BentoBrick else BentoMustardInk,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }
            BuddyActionRow(
                buddyName = buddyName,
                buddyPhone = buddyPhone,
                callContainer = if (declined) BentoSlate else BentoTeal,
                callContent = BentoOnTile,
                messageContainer = BentoSurface,
                messageContent = if (declined) BentoBrick else BentoMustardInk
            )
        }
        return
    }
    val escalating = state is HomeUiState.Escalating
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTeal,
        contentColor = BentoOnTile
    ) {
        BentoPill(
            text = stringResource(
                if (escalating) R.string.buddy14_sos_in_progress
                else R.string.buddy_watching_you
            ),
            containerColor = if (escalating) BentoSos else BentoMustard,
            contentColor = if (escalating) BentoOnTile else BentoMustardInk
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(
                name = buddyName,
                size = 56.dp,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buddyName,
                    color = BentoOnTile,
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (!escalating) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.home_buddy_alerted),
                        color = BentoOnTileMuted,
                        fontSize = 13.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }
        BuddyActionRow(
            buddyName = buddyName,
            buddyPhone = buddyPhone,
            callContainer = BentoMustard,
            callContent = BentoMustardInk,
            messageContainer = BentoSurface,
            messageContent = BentoTeal
        )
    }
}

/** Call / Message pills for the buddy, only when a real number was entered. */
@Composable
private fun BuddyActionRow(
    buddyName: String,
    buddyPhone: String?,
    callContainer: Color,
    callContent: Color,
    messageContainer: Color,
    messageContent: Color
) {
    if (buddyPhone.isNullOrBlank()) return
    val context = LocalContext.current
    // A failed call/message is reported inline under the pills, the
    // same way Nearby reports it inside the tapped tile — never
    // silently swallowed.
    var contactFailure by remember { mutableStateOf<Boolean?>(null) }
    Spacer(modifier = Modifier.height(14.dp))
    Row(modifier = Modifier.fillMaxWidth()) {
        BuddyActionPill(
            icon = Icons.Filled.Call,
            label = stringResource(R.string.buddy14_call),
            description = stringResource(R.string.home_buddy_call, buddyName),
            containerColor = callContainer,
            contentColor = callContent,
            modifier = Modifier.weight(1f),
            onClick = {
                val failed = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$buddyPhone"))
                    )
                }.isFailure
                contactFailure = if (failed) false else null
            }
        )
        Spacer(modifier = Modifier.width(10.dp))
        BuddyActionPill(
            icon = Icons.Filled.Message,
            label = stringResource(R.string.buddy14_message),
            description = stringResource(R.string.home_buddy_message, buddyName),
            containerColor = messageContainer,
            contentColor = messageContent,
            modifier = Modifier.weight(1f),
            onClick = {
                val failed = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$buddyPhone"))
                    )
                }.isFailure
                contactFailure = if (failed) true else null
            }
        )
    }
    val failure = contactFailure
    if (failure != null) {
        Spacer(modifier = Modifier.height(12.dp))
        MessageRow(
            icon = Icons.Filled.WarningAmber,
            title = stringResource(
                if (failure) R.string.nearby_no_sms_app
                else R.string.nearby_no_dialler
            ),
            containerColor = BentoBrickSoft,
            contentColor = BentoBrick
        )
    }
}

@Composable
private fun BuddyActionPill(
    icon: ImageVector,
    label: String,
    description: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .heightIn(min = 52.dp)
            // Merge, do not clear: clearing dropped the button role
            // Surface sets, so TalkBack never announced a button.
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            },
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 2.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = contentColor,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Trusted-contacts signpost: who really gets the SOS too, by name
 * and count, or one teaching line when none are saved yet. Tapping
 * opens the editor under You, as before.
 */
@Composable
private fun TrustedContactsCard(
    contacts: List<ContactEntity>?,
    onClick: () -> Unit
) {
    BentoColumnCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BentoTealSoft,
        contentColor = BentoInk,
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BentoIconChip(
                icon = Icons.Filled.People,
                containerColor = BentoSurface,
                contentColor = BentoTeal
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.buddy_trusted_contacts_sos),
                    color = BentoInk,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        // Null is still loading (or signed out):
                        // never claim none are saved yet.
                        contacts == null ->
                            stringResource(R.string.common_loading)
                        contacts.isEmpty() ->
                            stringResource(R.string.buddy14_contacts_hint)
                        else -> contacts.joinToString(", ") { it.name }
                    },
                    color = BentoSlate,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = BentoTeal
            )
        }
        if (!contacts.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                contacts.take(4).forEach { contact ->
                    ProfileAvatar(
                        name = contact.name,
                        size = 38.dp,
                        containerColor = BentoSurface,
                        contentColor = BentoTeal
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                if (contacts.size > 4) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(BentoTeal, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(
                                R.string.buddy14_contacts_more,
                                contacts.size - 4
                            ),
                            color = BentoOnTile,
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
        }
    }
}

/**
 * Read-only trusted contacts for the signpost card. Null until the
 * first read lands (or while signed out), so the card teaches
 * instead of claiming none are saved.
 */
class BuddyContactsViewModel(container: AppContainer) : ViewModel() {

    private val authRepository = container.authRepository
    private val contactDao = container.contactDao

    private val _contacts = MutableStateFlow<List<ContactEntity>?>(null)
    val contacts: StateFlow<List<ContactEntity>?> = _contacts.asStateFlow()

    private var contactsJob: Job? = null
    private var observedUid: String? = null

    init {
        refresh()
    }

    /** Re-reads for the signed-in account; a different account never inherits the list. */
    fun refresh() {
        val uid = authRepository.currentUser()?.uid
        if (uid == observedUid && contactsJob?.isActive == true) return
        observedUid = uid
        contactsJob?.cancel()
        if (uid == null) {
            _contacts.value = null
            return
        }
        contactsJob = viewModelScope.launch {
            contactDao.getAllForOwner(uid).collect { rows ->
                _contacts.value = rows
            }
        }
    }
}

class BuddyContactsViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(BuddyContactsViewModel::class.java)) {
            "Unknown ViewModel class: ${modelClass.name}"
        }
        return BuddyContactsViewModel(container) as T
    }
}
