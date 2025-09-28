cmake_minimum_required(VERSION 3.18.1)
project("ndimonitor")

# Create the library
add_library(ndimonitor SHARED ndi_wrapper.cpp)

# Find required libraries
find_library(log-lib log)
find_library(android-lib android)

# Create imported library for NDI - fix the path
add_library(ndi SHARED IMPORTED)
set_target_properties(ndi PROPERTIES
    IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libndi.so
)

# Link libraries
target_link_libraries(ndimonitor
    ${log-lib}
    ${android-lib}
    ndi
)