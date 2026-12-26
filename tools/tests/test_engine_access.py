import unittest

from support import RepoTest

NATIVE = """
private object ThingNative {
    @JvmStatic external fun poke(handle: Long, times: Int): Int
}
"""


REGISTRY = """
[writes_options]
ThingNative = ["setRegion"]
MsimeEngine = ["nativeSetOption"]
[leaves_options]
ThingNative = ["poke"]
"""

ENGINE = """
class MsimeEngine {
    private val owned = NativeHandle(create())
    internal fun <T> withHandle(block: (Long) -> T): T = owned.use(block)
    fun setOption(option: Int, value: Boolean) = withHandle { nativeSetOption(it, option, value) }
    private external fun nativeSetOption(handle: Long, option: Int, value: Boolean)
}
"""


class EngineAccessTest(RepoTest):
    def setUp(self):
        super().setUp()
        self.write("contracts/engine_access.toml", REGISTRY)

    def engine_file(self, body):
        self.kotlin("engine/ThingNative.kt", NATIVE + body)

    def test_a_call_on_the_held_handle_is_allowed(self):
        self.engine_file("fun MsimeEngine.poke(times: Int) = withHandle { ThingNative.poke(it, times) }")
        self.assertClean()

    def test_a_named_handle_is_allowed(self):
        self.engine_file("fun MsimeEngine.poke() = withHandle { session -> ThingNative.poke(session, 1) }")
        self.assertClean()

    def test_an_external_other_files_can_reach_is_blocked(self):
        self.kotlin("engine/ThingNative.kt", "object ThingNative {\n    @JvmStatic external fun poke(handle: Long)\n}")
        self.assertBlocked("engine-access", "别的文件调得到")

    def test_a_call_without_the_lock_is_blocked(self):
        self.engine_file("fun poke(stored: Long) = ThingNative.poke(stored, 1)")
        self.assertBlocked("engine-access", "不在持锁取到的句柄上调用")

    def test_a_call_on_another_pointer_inside_the_lock_is_blocked(self):
        self.engine_file("fun MsimeEngine.poke(stored: Long) = withHandle { ThingNative.poke(stored, 1) }")
        self.assertBlocked("engine-access", "不在持锁取到的句柄上调用")

    def test_a_returned_handle_is_blocked(self):
        self.engine_file("fun MsimeEngine.pointer(): Long = withHandle { it }")
        self.assertBlocked("engine-access", "带出持锁的调用")

    def test_a_stored_handle_is_blocked(self):
        self.engine_file("fun MsimeEngine.keep() = withHandle { saved = it }")
        self.assertBlocked("engine-access", "带出持锁的调用")

    def test_a_handle_given_to_a_function_of_the_same_name_is_blocked(self):
        self.engine_file("fun MsimeEngine.keep(other: Keeper) = withHandle { other.poke(it) }")
        self.assertBlocked("engine-access", "带出持锁的调用")

    def test_a_detached_reference_is_blocked(self):
        self.engine_file("val later = ThingNative::poke")
        self.assertBlocked("engine-access", "脱离了锁")

    def test_using_the_holder_any_other_way_is_blocked(self):
        self.engine_file("class Owner(value: Long) {\n    private val owned = NativeHandle(value)\n    val raw = owned\n}")
        self.assertBlocked("engine-access", "脱离锁")

    def test_taking_the_handle_outside_the_engine_package_is_blocked(self):
        self.kotlin("data/Stats.kt", "fun read(engine: MsimeEngine) = engine.withHandle { 1 }")
        self.assertBlocked("engine-access", "engine 包之外")

    def test_a_call_in_a_branch_inside_the_block_is_allowed(self):
        self.engine_file("""fun MsimeEngine.poke(n: Int) = withHandle {
    if (n > 0) {
        ThingNative.poke(it, n)
    } else {
        when (n) {
            0 -> {
                ThingNative.poke(it, 1)
            }
            else -> ThingNative.poke(it, 2)
        }
    }
}""")
        self.assertClean()

    def test_deferred_calls_in_the_block_are_blocked(self):
        for body in (
            "withHandle { s -> executor.execute { ThingNative.poke(s, 1) } }",
            "withHandle { thread { ThingNative.poke(it, 1) } }",
            "withHandle { s -> handler.post(Runnable { ThingNative.poke(s, 1) }) }",
            "withHandle { s -> scope.launch { ThingNative.poke(s, 1) } }",
            "withHandle { s -> lazy { ThingNative.poke(s, 1) } }",
            "withHandle { s -> { ThingNative.poke(s, 1) } }",
            "withHandle { s: Long -> list.asSequence().map { n -> ThingNative.poke(s, n) } }",
        ):
            with self.subTest(body):
                self.engine_file("fun MsimeEngine.poke() = " + body)
                self.assertBlocked("engine-access", "另一层 lambda")

    def test_an_aliased_native_object_is_blocked(self):
        self.engine_file("private val native = ThingNative")
        self.assertBlocked("engine-access", "别名")

    def test_a_call_on_the_next_line_without_the_lock_is_blocked(self):
        self.engine_file("fun poke(stored: Long) = ThingNative\n    .poke(stored, 1)")
        self.assertBlocked("engine-access", "不在持锁取到的句柄上调用")

    def test_an_unregistered_external_is_blocked(self):
        self.kotlin("engine/ThingNative.kt", "private object ThingNative {\n    external fun prod(handle: Long)\n}")
        self.assertBlocked("engine-access", "没登记")

    def test_a_handle_that_is_not_first_is_blocked(self):
        self.kotlin("engine/ThingNative.kt", "private object ThingNative {\n    external fun poke(n: Int, handle: Long)\n}")
        self.assertBlocked("engine-access", "不是第一个参数")

    def test_an_unlocked_call_of_another_native_function_is_blocked(self):
        self.engine_file("fun poke(nativeStored: Long) = ThingNative.poke(nativeStored, 1)")
        self.assertBlocked("engine-access", "不在持锁取到的句柄上调用")

    def test_only_the_two_job_calls_may_skip_the_lock(self):
        self.engine_file("""private external fun nativeJobCancel(handle: Long)
private external fun nativeJobRead(handle: Long)
fun stop(job: Long) = nativeJobCancel(job)""")
        self.write("contracts/engine_access.toml", REGISTRY.replace('["poke"]', '["poke", "nativeJobCancel", "nativeJobRead"]'))
        self.assertClean()
        self.engine_file("""private external fun nativeJobRead(handle: Long)
fun read(job: Long) = nativeJobRead(job)""")
        self.assertBlocked("engine-access", "nativeJobRead 不在持锁取到的句柄上调用")

    def test_a_holder_that_is_not_kept_in_a_property_is_blocked(self):
        self.engine_file("fun hold(value: Long) = keep(NativeHandle(value))")
        self.assertBlocked("engine-access", "没有直接存进属性")

    def test_a_block_passed_on_to_the_handle_is_blocked(self):
        self.engine_file("fun MsimeEngine.poke(action: (Long) -> Unit) = withHandle(action)")
        self.assertBlocked("engine-access", "不是 external 函数引用")

    def test_a_second_way_to_take_the_pointer_is_blocked(self):
        self.engine_file("class Owner(value: Long) {\n    private val owned = NativeHandle(value)\n    fun peek() = owned.take()\n}")
        self.assertBlocked("engine-access", "脱离锁")

    def options(self):
        self.kotlin("engine/ThingNative.kt", """private object ThingNative {
    external fun setRegion(handle: Long, country: String)
}

fun MsimeEngine.useRegion(country: String) = withHandle { ThingNative.setRegion(it, country) }
fun MsimeEngine.useHomeRegion() = useRegion("CN")""")

    def writer(self, body="fun MsimeEngine.writeRegion() = useRegion(\"CN\")"):
        self.kotlin("ime/EngineConfigurator.kt", body)

    def test_the_writer_may_write_options(self):
        self.options()
        self.writer()
        self.kotlin("ime/First.kt", "fun first(engine: MsimeEngine) = engine.writeRegion()")
        self.assertClean()

    def test_a_second_option_writer_is_blocked_whatever_it_is_called(self):
        self.options()
        for name in ("useRegion", "useHomeRegion"):
            with self.subTest(name):
                self.kotlin("ime/First.kt", "fun first(engine: MsimeEngine) = engine.%s()" % name)
                self.assertBlocked("engine-access", "唯一写方之外")

    def test_the_session_setter_is_blocked_outside_the_writer(self):
        self.kotlin("core/MsimeEngine.kt", ENGINE)
        self.kotlin("ime/First.kt", "fun first(engine: MsimeEngine) = engine.setOption(1, true)")
        self.assertBlocked("engine-access", "唯一写方之外写引擎选项（setOption）")

    def test_a_renamed_import_of_a_writer_is_blocked(self):
        self.options()
        self.kotlin("ime/First.kt", "", ("app.msime.android.engine.useRegion as region",))
        self.assertBlocked("engine-access", "改名导入")

    def test_a_second_caller_of_a_writer_entry_is_blocked(self):
        self.options()
        self.writer()
        self.kotlin("ime/First.kt", "fun first(engine: MsimeEngine) = engine.writeRegion()")
        self.kotlin("ime/Second.kt", "fun second(engine: MsimeEngine) = engine.writeRegion()")
        self.assertBlocked("engine-access", "调用文件")

    def test_a_second_caller_of_a_writer_member_is_blocked(self):
        self.options()
        self.writer("class EngineConfigurator {\n    fun apply(engine: MsimeEngine) = engine.useRegion(\"CN\")\n}")
        self.kotlin("ime/First.kt", "fun first(configurator: EngineConfigurator) = configurator.apply(engine)")
        self.kotlin("ime/Second.kt", "fun second(configurator: EngineConfigurator) = configurator.apply(engine)")
        self.assertBlocked("engine-access", "调用文件")

if __name__ == "__main__":
    unittest.main()
