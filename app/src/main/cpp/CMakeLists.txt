cmake_minimum_required(VERSION 3.22.1)
project(airplayfairplay)

add_library(airplayfairplay SHARED
    fairplay_jni.c
    playfair/playfair.c
    playfair/hand_garble.c
    playfair/modified_md5.c
    playfair/omg_hax.c
    playfair/sap_hash.c
)

target_include_directories(airplayfairplay PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/playfair
)

find_library(log-lib log)
target_link_libraries(airplayfairplay ${log-lib})

target_compile_options(airplayfairplay PRIVATE -O2 -Wno-unused-parameter)
