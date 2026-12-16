@T5 @US-5.03
Feature: US-5.03 The server turns itself off when nobody uses it
  As the admin
  I want the server to stop after a period without activity
  So that I do not waste battery or leave it open by mistake

  Activity means any request, or a heartbeat from a browser that has a book open.

  Background:
    Given the server is running with an idle timeout of 30 minutes

  @server @approved
  Scenario: Warning 2 minutes before stopping
    When 28 minutes pass without activity
    Then the notification shows "The server will stop in 2 minutes"
    And connected browsers receive "server.stopping" with 120 seconds and reason "idle"

  @server @approved
  Scenario: Stop after the timeout
    When 30 minutes pass without activity
    Then the server stops

  @server @approved
  Scenario: Reading in a browser keeps the server on
    Given a browser has "Dracula" open and sends a heartbeat every 30 seconds
    When 45 minutes pass without any other request
    Then the server is still running

  @ui @approved
  Scenario: Keep it running from the warning
    Given the notification shows "The server will stop in 2 minutes"
    When I tap "Keep running"
    Then the idle time starts again from zero

  @server @approved
  Scenario: The timeout follows the settings
    Given the setting "server.idle_timeout_min" is 60
    When 45 minutes pass without activity
    Then the server is still running
