# Desktop (Linux / Windows / macOS) and iOS build of the SMW core.
# The Android apps use app/jni/Android.mk instead; both build the same sources.
#
#   cmake -S desktop -B build-desktop -DCMAKE_BUILD_TYPE=Release
#   cmake --build build-desktop --config Release
#
# SDL2 comes from the vendored copy in app/jni/SDL2 (static) unless
# SMW_SYSTEM_SDL2=ON, which uses the system SDL2 (recommended on Linux).
cmake_minimum_required(VERSION 3.16)
project(smw C)

option(SMW_SYSTEM_SDL2 "Link against the system SDL2 instead of the vendored copy" OFF)
set(SMW_VERSION "1.0.0" CACHE STRING "Version shown in the iOS bundle")

set(SMW_SRC ${CMAKE_CURRENT_SOURCE_DIR}/../app/jni/SMW_SRC)
set(SMW_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/..)

if(SMW_SYSTEM_SDL2)
  find_package(SDL2 REQUIRED)
  set(SMW_SDL_LIBS SDL2::SDL2)
  if(TARGET SDL2::SDL2main)
    list(PREPEND SMW_SDL_LIBS SDL2::SDL2main)
  endif()
else()
  # SDL 2.28 still declares cmake_minimum_required < 3.5, which CMake 4 rejects.
  set(CMAKE_POLICY_VERSION_MINIMUM 3.5)
  set(SDL_SHARED OFF CACHE BOOL "" FORCE)
  set(SDL_STATIC ON CACHE BOOL "" FORCE)
  set(SDL_TEST OFF CACHE BOOL "" FORCE)
  set(SDL2_DISABLE_INSTALL ON CACHE BOOL "" FORCE)
  set(SDL_STATIC_PIC ON CACHE BOOL "" FORCE)
  add_subdirectory(${SMW_ROOT}/app/jni/SDL2 ${CMAKE_BINARY_DIR}/SDL2 EXCLUDE_FROM_ALL)
  set(SMW_SDL_LIBS SDL2main SDL2-static)
endif()

file(GLOB SMW_SOURCES
  ${SMW_SRC}/src/*.c
  ${SMW_SRC}/src/snes/*.c
  ${SMW_SRC}/src/smb1/*.c
  ${SMW_SRC}/src/smbll/*.c)
list(APPEND SMW_SOURCES ${SMW_SRC}/third_party/gl_core/gl_core_3_1.c)
if(WIN32)
  list(APPEND SMW_SOURCES ${SMW_SRC}/src/platform/win32/volume_control.c)
endif()

if(IOS)
  set(SMW_BUNDLE_RES
    ${SMW_SRC}/smw.ini
    ${SMW_ROOT}/wear/src/main/assets/smw_assets.bps
    ${CMAKE_CURRENT_SOURCE_DIR}/ios/LaunchScreen.storyboard)
  add_executable(smw MACOSX_BUNDLE ${SMW_SOURCES} ${SMW_BUNDLE_RES})
  set_source_files_properties(${SMW_BUNDLE_RES} PROPERTIES MACOSX_PACKAGE_LOCATION Resources)
  set_target_properties(smw PROPERTIES
    OUTPUT_NAME "SMW"
    MACOSX_BUNDLE_INFO_PLIST ${CMAKE_CURRENT_SOURCE_DIR}/ios/Info.plist.in
    MACOSX_BUNDLE_GUI_IDENTIFIER "io.github.gusdslara.smw"
    MACOSX_BUNDLE_BUNDLE_NAME "SMW"
    MACOSX_BUNDLE_SHORT_VERSION_STRING "${SMW_VERSION}"
    MACOSX_BUNDLE_BUNDLE_VERSION "${SMW_VERSION}"
    XCODE_ATTRIBUTE_TARGETED_DEVICE_FAMILY "1,2"
    XCODE_ATTRIBUTE_CODE_SIGNING_ALLOWED "NO"
    XCODE_ATTRIBUTE_CODE_SIGN_IDENTITY ""
    XCODE_ATTRIBUTE_IPHONEOS_DEPLOYMENT_TARGET "13.0")
else()
  add_executable(smw ${SMW_SOURCES})
endif()

target_include_directories(smw PRIVATE ${SMW_SRC} ${SMW_SRC}/src)
target_compile_definitions(smw PRIVATE SYSTEM_VOLUME_MIXER_AVAILABLE=0)
if(MSVC)
  target_compile_definitions(smw PRIVATE _CRT_SECURE_NO_WARNINGS)
  target_compile_options(smw PRIVATE /wd4244 /wd4018 /wd4267 /wd4996)
  set_property(TARGET smw PROPERTY MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")
  set_target_properties(smw PROPERTIES WIN32_EXECUTABLE ON)
else()
  target_compile_options(smw PRIVATE -fno-strict-aliasing)
endif()
target_link_libraries(smw PRIVATE ${SMW_SDL_LIBS})
if(UNIX AND NOT APPLE)
  target_link_libraries(smw PRIVATE m)
endif()
