package com.edde746.plezy.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse
import com.edde746.plezy.plex.tv.PlexFriend
import com.edde746.plezy.presentation.browse.PlebzFriendBadge
import com.edde746.plezy.presentation.home.PlebzFriendWatch
import com.edde746.plezy.presentation.home.PlebzFriendsFeed
import com.edde746.plezy.presentation.initialOf
import com.edde746.plezy.ui.image.RemoteImage
import com.edde746.plezy.ui.probe.layoutProbe

/**
 * Plebz: the friends who watched a title at a glance (Plebz 2.x's `FriendsWatchedSummary`): up to three pictures
 * overlapping by 30 %, then "Anna, Ben, Jonas +2". The pictures are [avatarSize], else 1.6 times the text. Nothing
 * without [watches]. Harness name `plebz.friends`.
 */
@Composable
internal fun PlebzFriendsSummary(watches: List<PlebzFriendWatch>, style: TextStyle, modifier: Modifier = Modifier, avatarSize: Dp? = null, color: Color = Color.Unspecified) {
    if (watches.isEmpty()) return
    val size = avatarSize ?: with(LocalDensity.current) { (style.fontSize.takeOrElse { 14.sp }).toDp() * 1.6f }
    val step = size * 0.7f
    val faces = watches.take(SHOWN)
    Row(modifier.layoutProbe("plebz.friends", reportsFocus = false), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = size + step * (faces.size - 1), height = size)) {
            // The first face on top, as 2.x stacks them.
            for (i in faces.indices.reversed()) PlebzFriendAvatar(faces[i].friend, size, Modifier.offset(x = step * i))
        }
        Spacer(Modifier.width(size * 0.4f))
        Text(PlebzFriendsFeed.namesOf(watches, SHOWN), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Plebz: a friend's picture, else their initial on their colour ([PlebzFriendsFeed.colourOf]). */
@Composable
internal fun PlebzFriendAvatar(friend: PlexFriend, size: Dp, modifier: Modifier = Modifier) {
    val initial: @Composable () -> Unit = {
        Box(Modifier.size(size).background(Color(PlebzFriendsFeed.colourOf(friend.name)), CircleShape), contentAlignment = Alignment.Center) {
            val fontSize = with(LocalDensity.current) { (size * 0.48f).toSp() }
            Text(initialOf(friend.name), color = Color.White, fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    Box(modifier.size(size).clip(CircleShape)) {
        RemoteImage(friend.avatarUrl, contentDescription = null, modifier = Modifier.size(size), fallback = initial)
    }
}

/**
 * Plebz: the friend who watched a title, on its poster (Plebz 2.x's `FriendWatchBadge`): their picture, their name
 * and when, on a capsule across the poster's foot, bottom start, clear of the end corner. Sized by the poster, not the
 * screen (words at 0.082 of its width, 9 to 15 sp; the picture 1.7 times that), black at 76 % under white words so it
 * reads on any artwork. Harness name `plebz.friendBadge`.
 */
@Composable
internal fun PlebzFriendPosterBadge(badge: PlebzFriendBadge, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.padding(start = 6.dp, end = 30.dp, bottom = 6.dp), contentAlignment = Alignment.BottomStart) {
        val size = (maxWidth * 0.082f).coerceIn(9.dp, 15.dp)
        val fontSize = with(LocalDensity.current) { size.toSp() }
        Row(
            Modifier
                .background(Color.Black.copy(alpha = 0.76f), CircleShape)
                .padding(start = size * 0.25f, top = size * 0.25f, end = size * 0.7f, bottom = size * 0.25f)
                .layoutProbe("plebz.friendBadge", reportsFocus = false),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlebzFriendAvatar(badge.friend, size * 1.7f)
            Spacer(Modifier.width(size * 0.45f))
            Text(
                badge.text,
                color = Color.White,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                lineHeight = fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val SHOWN = 3
