package com.drivecinema.app.core.lists

import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.devicesync.ProgressMerge

/**
 * Which of two versions of the same list or listed title is kept (FEAT-016): the newer one. At the same time, being on
 * the list beats being removed; the rest only makes every device choose the same one, whatever order it reads them in.
 */
object ListMerge {
    fun wins(candidate: UserListEntity, current: UserListEntity?): Boolean =
        current == null || LISTS.compare(candidate, current) > 0

    fun wins(candidate: ListItemEntity, current: ListItemEntity?): Boolean =
        current == null || ITEMS.compare(candidate, current) > 0

    /** A time from a wrong clock, far in the future, would win forever ([ProgressMerge.MAX_FUTURE_MS]). */
    fun isUsable(updatedAt: Long, now: Long): Boolean = updatedAt > 0L && updatedAt <= now + ProgressMerge.MAX_FUTURE_MS

    private val LISTS = compareBy<UserListEntity>({ it.updatedAt }, { it.deletedAt == null }, { it.name }, { it.createdAt })
    private val ITEMS = compareBy<ListItemEntity>({ it.updatedAt }, { it.removedAt == null }, { -it.addedAt })
}
