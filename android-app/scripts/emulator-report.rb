require 'json'
require 'rexml/document'

directory = ARGV.fetch(0)
status = {}
tests = []
File.foreach(File.join(directory, 'instrumentation.txt')) do |line|
  if match = line.match(/^INSTRUMENTATION_STATUS: ([^=]+)=(.*)$/)
    status[match[1]] = match[2]
  elsif match = line.match(/^INSTRUMENTATION_STATUS_CODE: (-?\d+)/)
    code = match[1].to_i
    if code != 1 && status['class'] && status['test']
      tests << {class: status['class'], name: status['test'], code: code}
    end
    status = {}
  end
end

summary = {
  device: 'Livelib_QA_API36 / Pixel 9 / Android 16 / API 36 / ARM64',
  tests: tests.size,
  passed: tests.count { |test| test[:code] == 0 },
  skipped: tests.count { |test| [-3, -4].include?(test[:code]) },
  failed: tests.count { |test| [-1, -2].include?(test[:code]) },
  screenshots: Dir.glob(File.join(directory, 'style-audit', '[0-9][0-9]-*.jpg')).size
}
File.write(File.join(directory, 'summary.json'), JSON.pretty_generate(summary) + "\n")

document = REXML::Document.new
suite = document.add_element('testsuite', {
  'name' => 'Livelib Android Emulator', 'tests' => summary[:tests].to_s,
  'failures' => summary[:failed].to_s, 'skipped' => summary[:skipped].to_s
})
tests.each do |test|
  result = suite.add_element('testcase', {'classname' => test[:class], 'name' => test[:name]})
  result.add_element('skipped') if [-3, -4].include?(test[:code])
  result.add_element('failure', {'message' => 'See instrumentation.txt'}) if [-1, -2].include?(test[:code])
end
File.open(File.join(directory, 'junit.xml'), 'w') { |out| document.write(out, 2) }
puts JSON.pretty_generate(summary)
