#!/usr/bin/env bash

../gradlew -p ../ spotlessApply 2> /dev/null | grep "BUILD"