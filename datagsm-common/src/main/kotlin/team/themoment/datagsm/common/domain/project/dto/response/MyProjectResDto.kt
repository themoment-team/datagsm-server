package team.themoment.datagsm.common.domain.project.dto.response

import io.swagger.v3.oas.annotations.media.Schema
import team.themoment.datagsm.common.domain.club.dto.internal.ClubSummaryDto
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectCategory
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectMemberRole
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectRequestStatus
import team.themoment.datagsm.common.domain.project.entity.constant.ProjectStatus
import team.themoment.datagsm.common.domain.student.dto.internal.ParticipantInfoDto
import team.themoment.datagsm.ksp.annotation.SdkExport

@SdkExport
data class MyProjectResDto(
    @field:Schema(description = "프로젝트 ID (아직 승인되지 않은 신규 신청이면 null)", example = "1", nullable = true)
    val projectId: Long?,
    @field:Schema(description = "심사 중이거나 거절된 신청 ID (승인 완료 상태면 null)", example = "5", nullable = true)
    val requestId: Long?,
    @field:Schema(description = "신청 상태")
    val requestStatus: ProjectRequestStatus,
    @field:Schema(description = "거절 사유 (거절된 경우에만 존재)", nullable = true)
    val rejectReason: String?,
    @field:Schema(description = "조회한 학생의 프로젝트 내 역할")
    val role: ProjectMemberRole,
    @field:Schema(description = "프로젝트 이름", example = "DataGSM 프로젝트")
    val name: String,
    @field:Schema(description = "프로젝트 설명", example = "학교 데이터를 제공하는 API 서비스")
    val description: String,
    @field:Schema(description = "프로젝트 서비스 시작 연도", example = "2024")
    val startYear: Int,
    @field:Schema(description = "프로젝트 종료 연도", example = "2025", nullable = true)
    val endYear: Int?,
    @field:Schema(description = "프로젝트 운영 상태 (승인된 프로젝트에만 존재)", nullable = true)
    val status: ProjectStatus?,
    @field:Schema(description = "프로젝트 카테고리 목록 (미분류이면 빈 목록)")
    val categories: Set<ProjectCategory>,
    @field:Schema(description = "프로젝트 아이콘 URL", example = "https://cdn.datagsm.kr/project-icons/uuid.png", nullable = true)
    val iconUrl: String?,
    @field:Schema(
        description = "프로젝트 아이콘 오브젝트 키. 수정 시 생략하면 이 값이 유지된다",
        example = "project-icons/3f2504e0-4f89-11d3-9a0c-0305e82c3301.png",
        nullable = true,
    )
    val iconKey: String?,
    @field:Schema(description = "프로젝트 배포 URL", example = "https://datagsm.kr", nullable = true)
    val deploymentUrl: String?,
    @field:Schema(description = "프로젝트 소유 동아리 정보", nullable = true)
    val club: ClubSummaryDto?,
    @field:Schema(description = "프로젝트 참여자 목록")
    val participants: List<ParticipantInfoDto>,
    @field:Schema(description = "프로젝트 리포지토리 URL 목록")
    val repositories: List<String>,
    @field:Schema(description = "프로젝트 기술 스택 목록")
    val techStacks: List<String>,
    @field:Schema(description = "조회한 학생의 삭제 신청 권한 보유 여부. 최초 등록자가 기록되지 않은 프로젝트는 false입니다.")
    val hasDeletionRequestPermission: Boolean,
)
