import React, { useEffect, useState, useMemo } from "react";
import {
  Box,
  Card,
  CardHeader,
  Divider,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  TableSortLabel,
  Typography,
  Chip,
  LinearProgress,
  IconButton,
  Tooltip,
  Grid,
  TextField,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  InputAdornment,
} from "@mui/material";
import {
  Refresh as RefreshIcon,
  Login as LoginIcon,
  Logout as LogoutIcon,
  ErrorOutline as ErrorIcon,
  Search as SearchIcon,
  Assessment as AssessmentIcon,
  Group as GroupIcon,
  Security as SecurityIcon,
} from "@mui/icons-material";
import { authApi } from "../../api/authApi";

// Configuration Constants for Enterprise Scale
const STATUS_CONFIG = {
  LOGIN: {
    label: "Active Session",
    color: "success",
    icon: <LoginIcon fontSize="small" />,
  },
  LOGOUT: {
    label: "Terminated",
    color: "default",
    icon: <LogoutIcon fontSize="small" />,
  },
};

const DEFAULT_ROWS_PER_PAGE = 10;

export const SupportPersonLogin = () => {
  const [data, setData] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState(null);

  // Grid State Management
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(DEFAULT_ROWS_PER_PAGE);
  const [orderBy, setOrderBy] = useState("time");
  const [order, setOrder] = useState("desc");

  // Filter States
  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");

  const loadData = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      // Integration Hook: Swap with actual production payload
      const res = await authApi.getSupportLogin();
      setData(Array.isArray(res?.data) ? res.data : []);
    } catch (error) {
      console.error("System Failure: Fetching Support Logs failed.", error);
      setErrorMessage(
        "System was unable to load audit records. Please try again.",
      );
      setData([]);
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  // Compute Summary Statistics (Extra Section)
  const metrics = useMemo(() => {
    const total = data.length;
    const active = data.filter((item) => item.status === "LOGIN").length;
    const terminated = total - active;
    const uniqueUsers = new Set(data.map((item) => item.email)).size;

    return { total, active, terminated, uniqueUsers };
  }, [data]);

  // Handle Sort Ordering
  const handleRequestSort = (property) => {
    const isAsc = orderBy === property && order === "asc";
    setOrder(isAsc ? "desc" : "asc");
    setOrderBy(property);
  };

  // Matrix Processing: Filter -> Sort -> Paginate
  const processedData = useMemo(() => {
    let filtered = [...data];

    if (searchQuery.trim() !== "") {
      const query = searchQuery.toLowerCase();
      filtered = filtered.filter(
        (item) =>
          item.email.toLowerCase().includes(query) ||
          item.id.toString().includes(query),
      );
    }

    if (statusFilter !== "ALL") {
      filtered = filtered.filter((item) => item.status === statusFilter);
    }

    return filtered.sort((a, b) => {
      if (b[orderBy] < a[orderBy]) return order === "asc" ? 1 : -1;
      if (b[orderBy] > a[orderBy]) return order === "asc" ? -1 : 1;
      return 0;
    });
  }, [data, searchQuery, statusFilter, order, orderBy]);

  const paginatedData = useMemo(() => {
    return processedData.slice(
      page * rowsPerPage,
      page * rowsPerPage + rowsPerPage,
    );
  }, [processedData, page, rowsPerPage]);

  return (
    <Box
      sx={{
        width: "100%",
        p: 1.5,
        boxSizing: "border-box",
        backgroundColor: "background.default",
      }}
    >
      {/* SECTION 1: Executive KPI Metrics Panel */}
      <Grid container spacing={1.5} sx={{ mb: 2 }}>
        {[
          {
            title: "Total Logs Analyzed",
            value: metrics.total,
            icon: <AssessmentIcon color="primary" />,
            desc: "Archived events",
          },
          {
            title: "Active Sessions",
            value: metrics.active,
            icon: <SecurityIcon color="success" />,
            desc: "Concurrent entries",
          },
          {
            title: "Terminated Sessions",
            value: metrics.terminated,
            icon: <LogoutIcon color="action" />,
            desc: "Closed connections",
          },
          {
            title: "Unique Operators",
            value: metrics.uniqueUsers,
            icon: <GroupIcon color="info" />,
            desc: "Authenticated identities",
          },
        ].map((card, i) => (
          <Grid item xs={12} sm={6} md={3} key={i}>
            <Card
              variant="outlined"
              sx={{
                p: 1.25,
                display: "flex",
                alignItems: "center",
                justifyContent: "between",
                borderRadius: 1,
              }}
            >
              <Box sx={{ flexGrow: 1 }}>
                <Typography
                  variant="caption"
                  color="text.secondary"
                  display="block"
                  sx={{ fontWeight: 600 }}
                >
                  {card.title}
                </Typography>
                <Typography
                  variant="h5"
                  sx={{ fontWeight: 700, my: 0.25, lineHeight: 1 }}
                >
                  {card.value}
                </Typography>
                <Typography
                  variant="caption"
                  color="text.disabled"
                  display="block"
                >
                  {card.desc}
                </Typography>
              </Box>
              <Box
                sx={{
                  backgroundColor: "action.hover",
                  p: 1,
                  borderRadius: 1,
                  display: "flex",
                }}
              >
                {card.icon}
              </Box>
            </Card>
          </Grid>
        ))}
      </Grid>

      {/* SECTION 2: Core Data Engine */}
      <Card
        variant="outlined"
        sx={{ borderColor: "divider", borderRadius: 1.5 }}
      >
        {/* Header Block */}
        <CardHeader
          title={
            <Typography
              variant="subtitle1"
              sx={{ fontWeight: 700, color: "text.primary" }}
            >
              Authentication Audit Logs
            </Typography>
          }
          subheader={
            <Typography variant="caption" color="text.secondary">
              Real-time system access tracking records
            </Typography>
          }
          sx={{ py: 1, px: 2 }}
          action={
            <Tooltip title="Refresh Registry">
              <IconButton
                onClick={loadData}
                disabled={isLoading}
                size="small"
                edge="end"
              >
                <RefreshIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          }
        />
        <Divider />

        {/* Dense Filtering Control Strip */}
        <Box
          sx={{
            p: 1.25,
            display: "flex",
            gap: 1.5,
            backgroundColor: "background.paper",
            flexWrap: "wrap",
          }}
        >
          <TextField
            size="small"
            placeholder="Search Identity or ID..."
            value={searchQuery}
            onChange={(e) => {
              setSearchQuery(e.target.value);
              setPage(0);
            }}
            sx={{
              flexGrow: 1,
              minWidth: "200px",
              "& .MuiInputBase-input": { py: 0.75 },
            }}
            InputProps={{
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon fontSize="small" color="disabled" />
                </InputAdornment>
              ),
            }}
          />
          <FormControl size="small" sx={{ minWidth: 160 }}>
            <InputLabel id="status-filter-label">Filter Status</InputLabel>
            <Select
              labelId="status-filter-label"
              value={statusFilter}
              label="Filter Status"
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setPage(0);
              }}
              sx={{ "& .MuiSelect-select": { py: 0.75 } }}
            >
              <MenuItem value="ALL">All Statuses</MenuItem>
              <MenuItem value="LOGIN">Active Session</MenuItem>
              <MenuItem value="LOGOUT">Terminated</MenuItem>
            </Select>
          </FormControl>
        </Box>
        <Divider />

        {/* Deterministic Linear Progress Indicator */}
        {isLoading && <LinearProgress sx={{ height: 2, mb: -0.25 }} />}

        <TableContainer sx={{ maxHeight: 500 }}>
          <Table stickyHeader size="small" aria-label="audit trail grid">
            <TableHead>
              <TableRow
                sx={{
                  "& th": {
                    backgroundColor: "background.neutral",
                    fontWeight: 600,
                    py: 1,
                  },
                }}
              >
                <TableCell width="12%">
                  <TableSortLabel
                    active={orderBy === "id"}
                    direction={orderBy === "id" ? order : "asc"}
                    onClick={() => handleRequestSort("id")}
                  >
                    ID
                  </TableSortLabel>
                </TableCell>
                <TableCell width="48%">
                  <TableSortLabel
                    active={orderBy === "email"}
                    direction={orderBy === "email" ? order : "asc"}
                    onClick={() => handleRequestSort("email")}
                  >
                    Identity / Email
                  </TableSortLabel>
                </TableCell>
                <TableCell width="18%">Status</TableCell>
                <TableCell width="22%">
                  <TableSortLabel
                    active={orderBy === "time"}
                    direction={orderBy === "time" ? order : "asc"}
                    onClick={() => handleRequestSort("time")}
                  >
                    Timestamp (UTC)
                  </TableSortLabel>
                </TableCell>
              </TableRow>
            </TableHead>

            <TableBody>
              {/* Critical State: Exception/Error Handling Row */}
              {errorMessage && (
                <TableRow>
                  <TableCell
                    colSpan={4}
                    align="center"
                    sx={{
                      py: 2,
                      color: "error.main",
                      backgroundColor: "error.lighter",
                    }}
                  >
                    <Box
                      sx={{
                        display: "flex",
                        alignItems: "center",
                        justifyContent: "center",
                        gap: 1,
                      }}
                    >
                      <ErrorIcon fontSize="small" />
                      <Typography variant="body2">{errorMessage}</Typography>
                    </Box>
                  </TableCell>
                </TableRow>
              )}

              {/* Empty Data Row Handling */}
              {!isLoading && paginatedData.length === 0 && !errorMessage && (
                <TableRow>
                  <TableCell
                    colSpan={4}
                    align="center"
                    sx={{ py: 4, color: "text.secondary" }}
                  >
                    No records match the current filter selection criteria.
                  </TableCell>
                </TableRow>
              )}

              {/* Data Presentation Node */}
              {paginatedData.map((row) => {
                const statusMeta =
                  STATUS_CONFIG[row.status] || STATUS_CONFIG.LOGOUT;
                return (
                  <TableRow
                    key={row.id}
                    hover
                    sx={{
                      "& td": { py: 0.5 }, // Compressed layout height
                      "&:last-child td, &:last-child th": { border: 0 },
                      transition:
                        "background-color 120ms cubic-bezier(0.4, 0, 0.2, 1)",
                    }}
                  >
                    <TableCell
                      sx={{ fontFamily: "Monospace", fontSize: "0.825rem" }}
                    >
                      #{row.id}
                    </TableCell>
                    <TableCell sx={{ fontWeight: 500 }}>{row.email}</TableCell>
                    <TableCell>
                      <Chip
                        icon={statusMeta.icon}
                        label={statusMeta.label}
                        color={statusMeta.color}
                        size="small"
                        variant="outlined"
                        sx={{
                          height: 18,
                          fontSize: "0.725rem",
                          fontWeight: 600,
                          "& .MuiChip-icon": { fontSize: "0.8rem", ml: 0.5 },
                        }}
                      />
                    </TableCell>
                    <TableCell
                      sx={{ color: "text.secondary", fontSize: "0.825rem" }}
                    >
                      {row.time}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </TableContainer>

        {/* Dense Pagination Control Plane */}
        <TablePagination
          rowsPerPageOptions={[5, 10, 25]}
          component="div"
          count={processedData.length}
          rowsPerPage={rowsPerPage}
          page={page}
          onPageChange={(_, newPage) => setPage(newPage)}
          onRowsPerPageChange={(e) => {
            setRowsPerPage(parseInt(e.target.value, 10));
            setPage(0);
          }}
          sx={{ borderTop: "1px solid", borderColor: "divider" }}
          size="small"
        />
      </Card>
    </Box>
  );
};

export default SupportPersonLogin;
