cmake_minimum_required(VERSION 3.22.1)
project(nexpty C)

add_library(nexpty SHARED pty_jni.c)
