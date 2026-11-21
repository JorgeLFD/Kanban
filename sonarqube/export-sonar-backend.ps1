$ErrorActionPreference = 'Stop'

$projectKey = 'kanban-backend'
$sonarUrl = 'http://localhost:9000'
$reportsDirectory = Join-Path $PSScriptRoot 'reports'
$jsonPath = Join-Path $reportsDirectory 'sonar-backend-report.json'
$csvPath = Join-Path $reportsDirectory 'sonar-backend-issues.csv'

if ([string]::IsNullOrWhiteSpace($env:SONAR_TOKEN)) {
    throw 'Define primero $env:SONAR_TOKEN en esta sesión de PowerShell. El token no se guarda en archivos.'
}

New-Item -ItemType Directory -Path $reportsDirectory -Force | Out-Null

$headers = @{ Authorization = "Bearer $($env:SONAR_TOKEN)" }

function Invoke-SonarGet {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Path,

        [hashtable] $Query = @{},

        [switch] $Optional
    )

    $queryString = ($Query.GetEnumerator() | ForEach-Object {
        '{0}={1}' -f [uri]::EscapeDataString([string]$_.Key), [uri]::EscapeDataString([string]$_.Value)
    }) -join '&'
    $uri = "$sonarUrl$Path"
    if ($queryString) {
        $uri += "?$queryString"
    }

    try {
        return Invoke-RestMethod -Method Get -Uri $uri -Headers $headers -TimeoutSec 30
    } catch {
        if ($Optional) {
            Write-Warning ("No se pudo consultar {0}; se marcará como no disponible." -f $Path)
            return $null
        }

        throw ("Error al consultar la API local de SonarQube ({0}). Comprueba que SonarQube está disponible y que " +
            "SONAR_TOKEN tiene permiso Browse sobre {1}.") -f $Path, $projectKey
    }
}

function Get-PropertyValue {
    param(
        [Parameter(Mandatory = $true)]
        [object] $Object,

        [Parameter(Mandatory = $true)]
        [string] $Name
    )

    $property = $Object.PSObject.Properties[$Name]
    if ($null -eq $property) {
        return $null
    }
    return $property.Value
}

function Convert-Issue {
    param(
        [Parameter(Mandatory = $true)]
        [object] $Issue
    )

    $component = Get-PropertyValue $Issue 'component'
    $filePath = Get-PropertyValue $Issue 'filePath'
    if ([string]::IsNullOrWhiteSpace([string]$filePath)) {
        $filePath = $component
    }

    [pscustomobject][ordered]@{
        Key          = Get-PropertyValue $Issue 'key'
        Rule         = Get-PropertyValue $Issue 'rule'
        Severity     = Get-PropertyValue $Issue 'severity'
        Type         = Get-PropertyValue $Issue 'type'
        Component    = $component
        FilePath     = $filePath
        Line         = Get-PropertyValue $Issue 'line'
        Message      = Get-PropertyValue $Issue 'message'
        Status       = Get-PropertyValue $Issue 'status'
        Resolution   = Get-PropertyValue $Issue 'resolution'
        Effort       = Get-PropertyValue $Issue 'effort'
        CreationDate = Get-PropertyValue $Issue 'creationDate'
        UpdateDate   = Get-PropertyValue $Issue 'updateDate'
        Tags         = @((Get-PropertyValue $Issue 'tags')) -join ', '
    }
}

$systemStatus = Invoke-SonarGet -Path '/api/system/status'
if ([string]$systemStatus.status -ne 'UP') {
    throw ("SonarQube no está listo. Estado recibido: {0}" -f $systemStatus.status)
}

$pageSize = 500
$page = 1
$totalIssues = $null
$issues = [System.Collections.Generic.List[object]]::new()

do {
    $issuesResponse = Invoke-SonarGet -Path '/api/issues/search' -Query @{
        componentKeys = $projectKey
        statuses      = 'OPEN,CONFIRMED,REOPENED,RESOLVED,CLOSED'
        p             = $page
        ps            = $pageSize
    }

    if ($null -eq $issuesResponse.issues -or $null -eq $issuesResponse.paging) {
        throw 'La respuesta de /api/issues/search no contiene los campos esperados issues y paging.'
    }

    if ($null -eq $totalIssues) {
        $totalIssues = [int]$issuesResponse.paging.total
        if ($totalIssues -lt 0) {
            throw 'La respuesta de /api/issues/search contiene un total inválido.'
        }
    }

    foreach ($issue in @($issuesResponse.issues)) {
        $issues.Add((Convert-Issue $issue))
    }

    $returnedOnPage = @($issuesResponse.issues).Count
    if ($returnedOnPage -eq 0 -and $issues.Count -lt $totalIssues) {
        throw ("La API dejó de devolver resultados en la página {0}: recuperados {1} de {2}." -f $page, $issues.Count, $totalIssues)
    }

    $page++
} while ($issues.Count -lt $totalIssues)

if ($issues.Count -ne $totalIssues) {
    throw ("La paginación terminó con una discrepancia: recuperados {0}, total indicado por la API {1}." -f $issues.Count, $totalIssues)
}

$metricKeys = @(
    'bugs',
    'vulnerabilities',
    'code_smells',
    'security_hotspots',
    'ncloc',
    'duplicated_lines_density',
    'coverage'
) -join ','
$measuresResponse = Invoke-SonarGet -Path '/api/measures/component' -Query @{
    component  = $projectKey
    metricKeys = $metricKeys
} -Optional

$metrics = [ordered]@{}
$availableMetricKeys = @()
if ($null -ne $measuresResponse -and $null -ne $measuresResponse.component) {
    foreach ($measure in @($measuresResponse.component.measures)) {
        $metrics[$measure.metric] = [ordered]@{
            Value    = Get-PropertyValue $measure 'value'
            BestValue = Get-PropertyValue $measure 'bestValue'
            Period   = Get-PropertyValue $measure 'period'
        }
        $availableMetricKeys += $measure.metric
    }
}

$unavailableMetricKeys = @('bugs', 'vulnerabilities', 'code_smells', 'security_hotspots', 'ncloc',
    'duplicated_lines_density', 'coverage') | Where-Object { $_ -notin $availableMetricKeys }

$qualityGate = Invoke-SonarGet -Path '/api/qualitygates/project_status' -Query @{ projectKey = $projectKey } -Optional
$qualityGateData = $null
if ($null -ne $qualityGate) {
    $qualityGateData = $qualityGate.projectStatus
}

$report = [ordered]@{
    ExportedAt       = (Get-Date).ToUniversalTime().ToString('o')
    SonarQubeUrl     = $sonarUrl
    SonarQubeVersion = $systemStatus.version
    Project          = [ordered]@{
        Key  = $projectKey
        Name = $projectKey
    }
    Metrics          = $metrics
    UnavailableMetrics = @($unavailableMetricKeys)
    QualityGate      = $qualityGateData
    IssuePaging      = [ordered]@{
        Total     = $totalIssues
        PageSize  = $pageSize
        PagesRead = $page - 1
    }
    Issues           = @($issues)
}

$report | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $jsonPath -Encoding utf8
@($issues) | Export-Csv -LiteralPath $csvPath -NoTypeInformation -Encoding utf8

Write-Host ("Informe JSON: {0}" -f $jsonPath)
Write-Host ("Issues CSV: {0}" -f $csvPath)
Write-Host ("Issues exportados: {0}" -f $issues.Count)