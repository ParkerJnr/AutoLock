cmake_minimum_required(VERSION 3.22.1)
project(autolock_engine LANGUAGES C CXX)

add_library(autolock_policy STATIC policy_math.c)
target_include_directories(autolock_policy PUBLIC ${CMAKE_CURRENT_SOURCE_DIR})
set_target_properties(autolock_policy PROPERTIES C_STANDARD 11 C_STANDARD_REQUIRED YES)

add_library(autolock_engine SHARED autolock_engine.cpp)
target_include_directories(autolock_engine PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_features(autolock_engine PRIVATE cxx_std_17)
target_link_libraries(autolock_engine PRIVATE autolock_policy log)
