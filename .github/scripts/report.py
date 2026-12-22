#!/usr/bin/env python3
"""Summarise a Gradle build as GitHub annotations (compile errors, failed tests, lint)."""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.getcwd()
LIMIT = 3800


def escape(text):
    return text.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')


def annotate(level, title, message):
    title = escape(title).replace(':', '%3A').replace(',', '%2C')
    print(f'::{level} title={title}::{escape(message)}')


def short(line):
    return line.replace('file://', '').replace(ROOT + '/', '')


def chunked(level, title, lines, max_chunks):
    chunk, size, count = [], 0, 0
    for line in lines:
        line = short(line)[:900]
        if size + len(line) > LIMIT and chunk:
            count += 1
            annotate(level, f'{title} {count}', '\n'.join(chunk))
            chunk, size = [], 0
            if count == max_chunks:
                return
        chunk.append(line)
        size += len(line) + 1
    if chunk:
        annotate(level, f'{title} {count + 1}', '\n'.join(chunk))


def gradle_errors(path):
    if not os.path.exists(path):
        return []
    lines = open(path, errors='replace').read().splitlines()
    found, i = [], 0
    while i < len(lines):
        line = lines[i]
        if line.startswith('e: ') or re.search(r'(^|\s)error:', line) or line.endswith(' FAILED'):
            found.append(line)
        if line.startswith('* What went wrong:'):
            j = i + 1
            while j < len(lines) and not lines[j].startswith('* Try:') and j - i < 25:
                found.append(lines[j])
                j += 1
            i = j
        i += 1
    seen, unique = set(), []
    for line in found:
        if line.strip() and line not in seen:
            seen.add(line)
            unique.append(line)
    return unique


def tests():
    totals, failures = {}, []
    patterns = ['**/build/test-results/**/*.xml', '**/build/outputs/androidTest-results/**/*.xml']
    for pattern in patterns:
        for path in glob.glob(pattern, recursive=True):
            try:
                root = ET.parse(path).getroot()
            except ET.ParseError:
                continue
            suites = [root] if root.tag == 'testsuite' else root.findall('testsuite')
            module = path.split('/build/')[0] + (' (device)' if 'androidTest' in path else '')
            for suite in suites:
                t = totals.setdefault(module, [0, 0, 0])
                t[0] += int(suite.get('tests', 0))
                t[1] += int(suite.get('failures', 0)) + int(suite.get('errors', 0))
                t[2] += int(suite.get('skipped', 0))
                for case in suite.findall('testcase'):
                    for bad in case.findall('failure') + case.findall('error'):
                        detail = (bad.get('message') or '') + '\n' + (bad.text or '')
                        frames = [l for l in detail.splitlines() if l.strip()]
                        ours = [l for l in frames[1:] if 'reelguard' in l][:4]
                        failures.append(f"{case.get('classname')}.{case.get('name')}: {frames[0][:500] if frames else ''}")
                        failures.extend('    ' + l.strip() for l in ours)
    return totals, failures


def lint():
    errors, warnings = [], {}
    for path in glob.glob('**/build/reports/lint-results-*.xml', recursive=True):
        for issue in ET.parse(path).getroot().findall('issue'):
            location = issue.find('location')
            where = ''
            if location is not None:
                where = f"{location.get('file', '')}:{location.get('line', '')}"
            text = f"{issue.get('id')} {where} {issue.get('message', '')}"
            if issue.get('severity') in ('Error', 'Fatal'):
                errors.append(text)
            else:
                warnings.setdefault(issue.get('id'), []).append(text)
    return errors, warnings


def main():
    log = sys.argv[1] if len(sys.argv) > 1 else 'gradle.log'
    chunked('error', 'build', gradle_errors(log), 4)
    totals, failures = tests()
    chunked('error', 'test failures', failures, 3)
    lint_errors, lint_warnings = lint()
    chunked('error', 'lint errors', lint_errors, 2)
    summary = [f'{m}: {t[0]} tests, {t[1]} failed, {t[2]} skipped' for m, t in sorted(totals.items())]
    if lint_warnings:
        summary.append('lint warnings: ' + ', '.join(f'{k}={len(v)}' for k, v in sorted(lint_warnings.items())))
        chunked('notice', 'lint warnings', [w[:300] for v in lint_warnings.values() for w in v], 1)
    for path in sorted(glob.glob('app/build/outputs/apk/*/*.apk')):
        summary.append(f'{path}: {os.path.getsize(path)} bytes')
    annotate('notice', 'summary', '\n'.join(summary) or 'no results')


if __name__ == '__main__':
    main()
