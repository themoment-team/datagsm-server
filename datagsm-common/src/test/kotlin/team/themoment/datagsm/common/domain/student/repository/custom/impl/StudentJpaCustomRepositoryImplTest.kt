package team.themoment.datagsm.common.domain.student.repository.custom.impl

import com.querydsl.jpa.HQLTemplates
import com.querydsl.jpa.impl.JPAQueryFactory
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import jakarta.persistence.EntityManager
import jakarta.persistence.Query
import org.springframework.data.domain.PageRequest
import team.themoment.datagsm.common.domain.student.entity.constant.StudentSortBy
import team.themoment.datagsm.common.global.constant.SortDirection

class StudentJpaCustomRepositoryImplTest :
    DescribeSpec({

        // DB 없이 정렬 조건만 확인하도록, 실행되는 JPQL에서 order by 절의 정렬 항목을 모은다
        fun captureOrders(search: StudentJpaCustomRepositoryImpl.() -> Unit): List<List<String>> {
            val jpqls = mutableListOf<String>()
            val entityManager = mockk<EntityManager>(relaxed = true)
            every { entityManager.createQuery(capture(jpqls)) } answers {
                val isIdQuery = jpqls.size == 1
                mockk<Query>(relaxed = true) {
                    every { resultList } returns if (isIdQuery) listOf(1L) else emptyList<Any>()
                }
            }

            StudentJpaCustomRepositoryImpl(JPAQueryFactory(HQLTemplates.DEFAULT, entityManager)).search()

            return jpqls.map { jpql ->
                jpql
                    .substringAfter("order by ", "")
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }
        }

        fun StudentJpaCustomRepositoryImpl.searchStudents(
            sortBy: StudentSortBy?,
            sortDirection: SortDirection,
        ) {
            searchStudentsWithPaging(
                id = null,
                name = null,
                email = null,
                grade = null,
                classNum = null,
                number = null,
                sex = null,
                role = null,
                dormitoryRoom = null,
                specialty = null,
                major = null,
                githubId = null,
                includeGraduates = false,
                includeWithdrawn = false,
                onlyEnrolled = false,
                pageable = PageRequest.of(0, 20),
                sortBy = sortBy,
                sortDirection = sortDirection,
            )
        }

        fun StudentJpaCustomRepositoryImpl.searchRegisteredStudents(
            sortBy: StudentSortBy?,
            sortDirection: SortDirection,
        ) {
            searchRegisteredStudentsWithPaging(
                id = null,
                name = null,
                email = null,
                grade = null,
                classNum = null,
                number = null,
                sex = null,
                role = null,
                dormitoryRoom = null,
                specialty = null,
                major = null,
                githubId = null,
                includeGraduates = false,
                includeWithdrawn = false,
                onlyEnrolled = false,
                pageable = PageRequest.of(0, 20),
                sortBy = sortBy,
                sortDirection = sortDirection,
            )
        }

        val searches =
            mapOf<String, StudentJpaCustomRepositoryImpl.(StudentSortBy?, SortDirection) -> Unit>(
                "searchStudentsWithPaging" to { sortBy, direction -> searchStudents(sortBy, direction) },
                "searchRegisteredStudentsWithPaging" to { sortBy, direction -> searchRegisteredStudents(sortBy, direction) },
            )

        describe("StudentJpaCustomRepositoryImpl 클래스의") {
            searches.forEach { (methodName, search) ->
                describe("$methodName 메서드는") {
                    (StudentSortBy.entries - StudentSortBy.ID).forEach { sortBy ->
                        SortDirection.entries.forEach { direction ->
                            context("$sortBy $direction 정렬로 조회할 때") {
                                it("ID 조회와 내용 조회 모두 마지막에 ID 오름차순으로 순서를 확정해야 한다") {
                                    // When
                                    val orders = captureOrders { search(sortBy, direction) }

                                    // Then
                                    orders shouldHaveSize 2
                                    orders.forEach {
                                        (it.size > 1) shouldBe true
                                        it.last() shouldBe "studentJpaEntity.id asc"
                                    }
                                }
                            }
                        }
                    }

                    SortDirection.entries.forEach { direction ->
                        context("ID $direction 정렬로 조회할 때") {
                            it("요청한 방향의 ID 정렬만 적용해야 한다") {
                                // When
                                val orders = captureOrders { search(StudentSortBy.ID, direction) }

                                // Then
                                val expected = listOf("studentJpaEntity.id ${direction.name.lowercase()}")
                                orders shouldBe listOf(expected, expected)
                            }
                        }
                    }

                    context("정렬 기준 없이 조회할 때") {
                        it("ID 오름차순으로 정렬해야 한다") {
                            // When
                            val orders = captureOrders { search(null, SortDirection.DESC) }

                            // Then
                            val expected = listOf("studentJpaEntity.id asc")
                            orders shouldBe listOf(expected, expected)
                        }
                    }
                }
            }
        }
    })
