package dev.jdtech.jellyfin.repository

import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.danmu.DanmuXmlParser
import dev.jdtech.jellyfin.models.DanmuComment
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.extensions.get
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.ItemFields
import timber.log.Timber

/**
 * Loads the XML danmu file that sits next to a video on the Jellyfin server.
 *
 * Two sources are tried in order:
 * 1. The optional `jellyfin-plugin-danmu` API, which exposes the sidecar XML by item id.
 * 2. A sibling item in the video's own folder whose file name (without extension) matches the
 *    video's file name. This works for XML files that Jellyfin indexes as library items.
 *
 * Failures are swallowed deliberately: danmu is an optional overlay and must never break playback.
 */
class DanmuRepositoryImpl(private val jellyfinApi: JellyfinApi) : DanmuRepository {
    override suspend fun getDanmuComments(itemId: UUID): List<DanmuComment> =
        withContext(Dispatchers.IO) {
            val fromPlugin = runCatching {
                loadFromPlugin(itemId)
            }
                .getOrElse {
                    Timber.d(it, "Danmu plugin API unavailable for $itemId")
                    emptyList()
                }
            if (fromPlugin.isNotEmpty()) return@withContext fromPlugin

            runCatching { loadFromSiblingFile(itemId) }
                .getOrElse {
                    Timber.d(it, "No danmu sibling file found for $itemId")
                    emptyList()
                }
        }

    private suspend fun loadFromPlugin(itemId: UUID): List<DanmuComment> {
        val bytes =
            jellyfinApi.api
                .get<ByteArray>(
                    pathTemplate = "/api/danmu/{itemId}/raw",
                    pathParameters = mapOf("itemId" to itemId),
                )
                .content
        return DanmuXmlParser.parse(bytes)
    }

    private suspend fun loadFromSiblingFile(itemId: UUID): List<DanmuComment> {
        val item =
            jellyfinApi.api
                .get<BaseItemDto>(
                    pathTemplate = "/Items/{itemId}",
                    pathParameters = mapOf("itemId" to itemId),
                    queryParameters =
                        mapOf(
                            "fields" to listOf(ItemFields.PATH, ItemFields.PARENT_ID),
                        ),
                )
                .content

        val parentId = item.parentId ?: return emptyList()
        val videoFileName =
            (item.path ?: item.name.orEmpty())
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .substringBeforeLast('.')
        if (videoFileName.isBlank()) return emptyList()

        val siblings =
            jellyfinApi.api
                .get<BaseItemDtoQueryResult>(
                    pathTemplate = "/Items",
                    queryParameters =
                        buildMap {
                            put("parentId", parentId)
                            put("fields", listOf(ItemFields.PATH))
                            put("recursive", false)
                        },
                )
                .content
                .items
                .orEmpty()

        val xmlItem =
            siblings.firstOrNull { candidate ->
                val path = candidate.path ?: return@firstOrNull false
                if (!path.endsWith(".xml", ignoreCase = true)) return@firstOrNull false
                path
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .substringBeforeLast('.')
                    .equals(videoFileName, ignoreCase = true)
            } ?: return emptyList()

        val bytes = jellyfinApi.libraryApi.getFile(xmlItem.id).content
        return DanmuXmlParser.parse(bytes)
    }
}
