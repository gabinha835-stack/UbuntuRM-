#pragma once
#include <stdint.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <math.h>
#ifdef __cplusplus
extern "C" {
#endif
uint32_t millis(void);
#ifdef __cplusplus
}
#include <string>
#include <algorithm>
using std::min; using std::max;
class String {
public:
    std::string s;
    String() {}
    String(const char *c) : s(c ? c : "") {}
    String(int v) : s(std::to_string(v)) {}
    String(unsigned v) : s(std::to_string(v)) {}
    const char *c_str() const { return s.c_str(); }
    unsigned length() const { return s.size(); }
    String operator+(const String &o) const { String r; r.s = s + o.s; return r; }
    String operator+(const char *o) const { String r; r.s = s + o; return r; }
    String &operator+=(const String &o) { s += o.s; return *this; }
    String &operator+=(const char *o) { s += o; return *this; }
    String &operator=(const char *o) { s = o; return *this; }
};
#endif
