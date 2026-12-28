package team.themoment.datagsm.web.domain.student.service

import team.themoment.datagsm.common.domain.club.entity.ClubJpaEntity
import team.themoment.datagsm.common.domain.event.dto.internal.EventDispatchRequested
import team.themoment.datagsm.common.domain.student.dto.request.UpdateStudentReqDto
import team.themoment.datagsm.common.domain.student.dto.response.StudentResDto
import team.themoment.datagsm.common.domain.student.entity.StudentEditRequestJpaEntity

interface ModifyStudentService {
    fun execute(
        studentId: Long,
        reqDto: UpdateStudentReqDto,
    ): StudentResDto

    fun applyEdit(
        request: StudentEditRequestJpaEntity,
        majorClub: ClubJpaEntity?,
        autonomousClub: ClubJpaEntity?,
    ): EventDispatchRequested?
}
