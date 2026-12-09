cmake_minimum_required(VERSION 3.22.1)
project(mobilestudio_native C CXX)

set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT DEFINED PYTHON_VERSION)
    set(PYTHON_VERSION "3.14")
endif()

if(NOT DEFINED PYEXEC_OUT)
    set(PYEXEC_OUT "${CMAKE_BINARY_DIR}/pyexec")
endif()

add_library(studio_native SHARED pty.cpp)
target_link_libraries(studio_native log)

add_executable(pyexec pyexec.c)
target_compile_definitions(pyexec PRIVATE PYTHON_VERSION="${PYTHON_VERSION}")
target_link_libraries(pyexec dl)
set_target_properties(pyexec PROPERTIES
    RUNTIME_OUTPUT_DIRECTORY "${PYEXEC_OUT}/${ANDROID_ABI}"
    OUTPUT_NAME "pythonbin"
    PREFIX "lib"
    SUFFIX ".so"
)

add_dependencies(studio_native pyexec)
