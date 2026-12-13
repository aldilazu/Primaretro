from pathlib import Path

# 1. Enable async_shader_compilation by default in settings.h
sh = Path("src/common/settings.h")
sh_txt = sh.read_text(encoding="utf-8")
old_sh = "SwitchableSetting<bool> async_shader_compilation{false, Keys::async_shader_compilation};"
new_sh = "SwitchableSetting<bool> async_shader_compilation{true, Keys::async_shader_compilation};"
assert old_sh in sh_txt, "async_shader_compilation anchor not found in settings.h!"
sh.write_text(sh_txt.replace(old_sh, new_sh, 1), encoding="utf-8")

# 2. Expose citra_async_shader_compilation in core_settings.cpp
cs = Path("src/citra_libretro/core_settings.cpp")
cs_txt = cs.read_text(encoding="utf-8")

old_key = 'static constexpr const char* use_disk_shader_cache = citra_setting(BaseKeys::use_disk_shader_cache);'
new_key = (
    'static constexpr const char* use_disk_shader_cache = citra_setting(BaseKeys::use_disk_shader_cache);\n'
    'static constexpr const char* async_shader_compilation = "citra_async_shader_compilation";'
)
assert old_key in cs_txt, "use_disk_shader_cache key anchor not found!"
cs_txt = cs_txt.replace(old_key, new_key, 1)

old_opt = """    {
        config::graphics::use_disk_shader_cache,"""
new_opt = """    {
        config::graphics::async_shader_compilation,
        "Async Shader Compilation",
        "Async Shader Compilation",
        "Compile Vulkan graphics shaders asynchronously in background threads to eliminate stutter.",
        nullptr,
        config::category::graphics,
        {
            { config::enabled, "Enabled" },
            { config::disabled, "Disabled" },
            { nullptr, nullptr }
        },
        config::enabled
    },
    {
        config::graphics::use_disk_shader_cache,"""
assert old_opt in cs_txt, "use_disk_shader_cache option anchor not found!"
cs_txt = cs_txt.replace(old_opt, new_opt, 1)

old_parse = "    Settings::values.use_disk_shader_cache ="
new_parse = (
    "    Settings::values.async_shader_compilation =\n"
    "        LibRetro::FetchVariable(config::graphics::async_shader_compilation, config::enabled) ==\n"
    "        config::enabled;\n\n"
    "    Settings::values.use_disk_shader_cache ="
)
assert old_parse in cs_txt, "use_disk_shader_cache parse anchor not found!"
cs_txt = cs_txt.replace(old_parse, new_parse, 1)

cs.write_text(cs_txt, encoding="utf-8")
print("Patched Azahar cleanly for Async Shader Compilation!")
