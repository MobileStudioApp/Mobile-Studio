#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>

#ifndef PYTHON_VERSION
#define PYTHON_VERSION "3.14"
#endif

typedef int (*py_bytes_main_fn)(int, char **);

int main(int argc, char **argv) {
    const char *soname = "libpython" PYTHON_VERSION ".so";
    void *handle = dlopen(soname, RTLD_NOW | RTLD_GLOBAL);
    if (handle == NULL) {
        fprintf(stderr, "python launcher: cannot load %s: %s\n", soname, dlerror());
        return 127;
    }
    py_bytes_main_fn entry = (py_bytes_main_fn) dlsym(handle, "Py_BytesMain");
    if (entry == NULL) {
        fprintf(stderr, "python launcher: Py_BytesMain not found in %s\n", soname);
        return 127;
    }
    return entry(argc, argv);
}
