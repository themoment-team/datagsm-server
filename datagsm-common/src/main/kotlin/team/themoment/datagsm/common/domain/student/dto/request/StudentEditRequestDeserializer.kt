package team.themoment.datagsm.common.domain.student.dto.request

import team.themoment.datagsm.common.domain.student.entity.constant.StudentEditField
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer

class StudentEditRequestDeserializer : ValueDeserializer<ApplyStudentEditReqDto>() {
    override fun deserialize(
        p: JsonParser,
        ctxt: DeserializationContext,
    ): ApplyStudentEditReqDto {
        val body = ctxt.readTree(p)
        val selected = body.path("fields")
        if (!selected.isArray || selected.isEmpty) {
            return ctxt.reportInputMismatch(this, "변경할 항목을 선택해야 합니다.")
        }
        val fields =
            selected.mapTo(mutableSetOf()) { node ->
                StudentEditField.entries.find { it.name == node.asString() }
                    ?: return ctxt.reportInputMismatch(this, "지원하지 않는 변경 항목입니다.")
            }
        // 명시적인 null만 소속 해제로 처리하므로 역직렬화 전에 키 존재 여부를 검사한다.
        if (body.propertyNames() != fields.map { it.key }.toSet() + "fields") {
            return ctxt.reportInputMismatch(this, "선택한 항목과 입력한 값이 일치하지 않습니다.")
        }
        val room = body.get("dormitoryRoomNumber")
        if (room != null && (!room.isIntegralNumber || !room.canConvertToInt())) {
            return ctxt.reportInputMismatch(this, "기숙사 호실은 정수로 입력해야 합니다.")
        }

        fun clubId(key: String): Long? {
            val id = body.get(key) ?: return null
            if (id.isNull) return null
            if (!id.isIntegralNumber || !id.canConvertToLong() || id.longValue() <= 0) {
                return ctxt.reportInputMismatch(this, "동아리 ID는 양의 정수로 입력해야 합니다.")
            }
            return id.longValue()
        }

        return ApplyStudentEditReqDto(fields, room?.intValue(), clubId("majorClubId"), clubId("autonomousClubId"))
    }
}
