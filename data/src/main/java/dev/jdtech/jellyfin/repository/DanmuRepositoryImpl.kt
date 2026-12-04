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
 * 读取 Jellyfin 服务器上与视频放在同一目录的 XML 弹幕文件。
 *
 * 按以下顺序尝试两种来源：
 * 1. 可选的 `jellyfin-plugin-danmu` 插件 API，它按条目 id 暴露同名边车 XML；
 * 2. 视频所在目录中文件名（不含扩展名）与视频相同的兄弟条目，适用于被 Jellyfin 索引为媒体项的 XML。
 *
 * 这里刻意吞掉所有异常：弹幕只是可选叠加层，绝不能影响播放。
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
