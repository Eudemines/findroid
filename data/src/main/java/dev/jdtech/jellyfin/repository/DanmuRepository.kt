package dev.jdtech.jellyfin.repository

import dev.jdtech.jellyfin.models.DanmuComment
import java.util.UUID

interface DanmuRepository {
    /** Returns the danmu comments belonging to [itemId], or an empty list when none exist. */
    suspend fun getDanmuComments(itemId: UUID): List<DanmuComment>
}
