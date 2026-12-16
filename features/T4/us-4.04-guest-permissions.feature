@T4 @US-4.04
Feature: US-4.04 Download and upload permissions for each guest
  As the admin
  I want to decide whether a guest may download or upload books
  So that I can trust some friends more than others

  Background:
    Given the shelf "Novels" with "Emma" is shared with the guest "Marco"

  @web @approved
  Scenario: By default a guest cannot download or upload
    When "Marco" opens his library
    Then he sees no "Download" button and no upload area

  @server @approved
  Scenario: The server refuses what is not allowed
    When "Marco" asks for the file of "Emma" as a download
    Then the answer is "forbidden"
    When "Marco" uploads "calculus.pdf"
    Then the answer is "forbidden"

  @server @approved
  Scenario: The guest can still read the book
    When "Marco" asks for the file of "Emma" to read it
    Then he receives the file

  @server @approved
  Scenario: Allow downloads for one guest
    Given "Novels" is also shared with the guest "Giulia"
    When I allow "Marco" to download
    Then "Marco" can download "Emma"
    And the guest "Giulia" still cannot download

  @server @approved
  Scenario: Allow uploads for one guest
    Given I allowed "Marco" to upload
    When "Marco" uploads "calculus.pdf"
    Then the book is added to the library
    And the book was added by "Marco"
