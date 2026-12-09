#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

#include <string>
#include <vector>

namespace {

std::string toStdString(JNIEnv *env, jstring value) {
    if (value == nullptr) return std::string();
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string out(chars == nullptr ? "" : chars);
    if (chars != nullptr) env->ReleaseStringUTFChars(value, chars);
    return out;
}

std::vector<std::string> toStringVector(JNIEnv *env, jobjectArray array) {
    std::vector<std::string> out;
    if (array == nullptr) return out;
    jsize count = env->GetArrayLength(array);
    out.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        jstring item = static_cast<jstring>(env->GetObjectArrayElement(array, i));
        out.push_back(toStdString(env, item));
        if (item != nullptr) env->DeleteLocalRef(item);
    }
    return out;
}

std::vector<char *> toCArray(std::vector<std::string> &strings) {
    std::vector<char *> out;
    out.reserve(strings.size() + 1);
    for (auto &s : strings) out.push_back(const_cast<char *>(s.c_str()));
    out.push_back(nullptr);
    return out;
}

}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_mobilestudio_terminal_Pty_nativeStart(JNIEnv *env, jclass, jstring jcommand, jstring jcwd,
                                               jobjectArray jargs, jobjectArray jenv, jint rows,
                                               jint cols) {
    std::string command = toStdString(env, jcommand);
    std::string cwd = toStdString(env, jcwd);
    std::vector<std::string> args = toStringVector(env, jargs);
    std::vector<std::string> envs = toStringVector(env, jenv);
    std::vector<char *> argv = toCArray(args);
    std::vector<char *> envp = toCArray(envs);

    int master = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (master < 0) return nullptr;

    char slaveName[128];
    if (grantpt(master) != 0 || unlockpt(master) != 0 ||
        ptsname_r(master, slaveName, sizeof(slaveName)) != 0) {
        close(master);
        return nullptr;
    }

    struct termios tio;
    if (tcgetattr(master, &tio) == 0) {
        tio.c_iflag |= IUTF8;
        tio.c_iflag &= ~(IXON | IXOFF);
        tcsetattr(master, TCSANOW, &tio);
    }

    struct winsize size;
    memset(&size, 0, sizeof(size));
    size.ws_row = static_cast<unsigned short>(rows);
    size.ws_col = static_cast<unsigned short>(cols);
    ioctl(master, TIOCSWINSZ, &size);

    pid_t pid = fork();
    if (pid < 0) {
        close(master);
        return nullptr;
    }

    if (pid == 0) {
        sigset_t mask;
        sigemptyset(&mask);
        sigprocmask(SIG_SETMASK, &mask, nullptr);
        setsid();
        int slave = open(slaveName, O_RDWR);
        if (slave < 0) _exit(126);
        ioctl(slave, TIOCSCTTY, 0);
        dup2(slave, 0);
        dup2(slave, 1);
        dup2(slave, 2);
        if (slave > 2) close(slave);
        for (int fd = 3; fd < 256; ++fd) close(fd);
        if (!cwd.empty()) {
            if (chdir(cwd.c_str()) != 0) {
                _exit(126);
            }
        }
        execve(command.c_str(), argv.data(), envp.data());
        _exit(127);
    }

    jint result[2] = {static_cast<jint>(pid), static_cast<jint>(master)};
    jintArray out = env->NewIntArray(2);
    env->SetIntArrayRegion(out, 0, 2, result);
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mobilestudio_terminal_Pty_nativeResize(JNIEnv *, jclass, jint fd, jint rows, jint cols) {
    struct winsize size;
    memset(&size, 0, sizeof(size));
    size.ws_row = static_cast<unsigned short>(rows);
    size.ws_col = static_cast<unsigned short>(cols);
    ioctl(fd, TIOCSWINSZ, &size);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_mobilestudio_terminal_Pty_nativeWaitFor(JNIEnv *, jclass, jint pid) {
    int status = 0;
    pid_t result;
    do {
        result = waitpid(static_cast<pid_t>(pid), &status, 0);
    } while (result < 0 && errno == EINTR);
    if (result < 0) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return -WTERMSIG(status);
    return -1;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mobilestudio_terminal_Pty_nativeKill(JNIEnv *, jclass, jint pid, jint signal) {
    if (pid > 0) kill(static_cast<pid_t>(pid), signal);
}
