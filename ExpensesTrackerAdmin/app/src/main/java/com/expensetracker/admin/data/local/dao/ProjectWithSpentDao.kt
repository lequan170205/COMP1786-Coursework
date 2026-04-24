package com.expensetracker.admin.data.local.dao

import androidx.room.Embedded
import com.expensetracker.admin.data.local.entity.ProjectEntity

/**
 * Room POJO for [ProjectDao.getAllProjectsWithSpent].
 * Uses @Embedded so Room can deserialize all ProjectEntity columns automatically,
 * combined with the aggregated total_spent column from the LEFT JOIN.
 */
data class ProjectWithSpentDao(
    @Embedded
    val project: ProjectEntity,

    /** Total USD spent across all non-deleted expenses. NULL if project has no expenses. */
    val total_spent: Double?,
)
