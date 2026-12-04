package dev.jdtech.jellyfin.repository

import dev.jdtech.jellyfin.models.DanmuComment
import java.util.UUID

interface DanmuRepository {
    /** 返回属于 [itemId] 的弹幕列表；不存在时返回空列表。 */
    suspend fun getDanmuComments(itemId: UUID): List<DanmuComment>
}
