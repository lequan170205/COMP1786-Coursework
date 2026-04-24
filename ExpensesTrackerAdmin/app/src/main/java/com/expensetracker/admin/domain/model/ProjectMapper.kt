package com.expensetracker.admin.domain.model

import com.expensetracker.admin.data.local.entity.ProjectEntity

/** Maps between the database entity and the domain model. */
object ProjectMapper {

    fun ProjectEntity.toDomain(): Project = Project(
        projectId = projectId,
        projectCode = projectCode,
        projectName = projectName,
        projectDescription = projectDescription,
        startDate = startDate,
        endDate = endDate,
        projectManager = projectManager,
        projectStatus = ProjectStatus.fromString(projectStatus),
        projectBudget = projectBudget,
        specialRequirements = specialRequirements,
        clientDepartment = clientDepartment,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastSyncedAt = lastSyncedAt,
        isSynced = isSynced,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
    )

    fun Project.toEntity(): ProjectEntity = ProjectEntity(
        projectId = projectId,
        projectCode = projectCode,
        projectName = projectName,
        projectDescription = projectDescription,
        startDate = startDate,
        endDate = endDate,
        projectManager = projectManager,
        projectStatus = projectStatus.name,
        projectBudget = projectBudget,
        specialRequirements = specialRequirements,
        clientDepartment = clientDepartment,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastSyncedAt = lastSyncedAt,
        isSynced = isSynced,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
    )
}
